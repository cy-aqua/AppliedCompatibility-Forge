package github.formlessdragon.appcompat.mixin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that no {@code @Mixin}-annotated class (and no non-plugin class inside a declared mixin
 * package) is ever referenced at runtime in bytecode by other {@code @Mixin} classes, bridge
 * helpers, or any non-plugin class in AppliedCompatibility.
 * <p>
 * SpongeMixin forbids {@code LaunchClassLoader} from loading {@code @Mixin} classes or classes in
 * configured mixin packages at runtime (throwing {@code ClassNotFoundException: ... in invalid
 * class cache} / {@code NoClassDefFoundError}).
 */
class MixinBytecodeIsolationTest {

    private static final String MIXIN_ANNOTATION_DESC = "Lorg/spongepowered/asm/mixin/Mixin;";

    @Test
    void productionClassesNeverReferenceMixinTypesOrMixinPackageInnerClasses() throws Exception {
        final File codeSource = resolveProductionClassesRoot();
        final Map<String, ClassNode> allClasses = new TreeMap<>();
        final Set<String> mixinClasses = new TreeSet<>();
        final Set<String> mixinPackages = new TreeSet<>();
        final Set<String> mixinPlugins = new TreeSet<>();

        if (codeSource.isDirectory()) {
            scanDirectory(codeSource, "", allClasses, mixinClasses, mixinPackages, mixinPlugins);
        } else {
            scanJar(codeSource, allClasses, mixinClasses, mixinPackages, mixinPlugins);
        }

        assertTrue(allClasses.size() > 100, "Expected production classes to be discovered, found " + allClasses.size());
        assertTrue(mixinClasses.size() >= 70, "Expected @Mixin classes to be discovered, found " + mixinClasses.size());
        assertTrue(mixinPackages.size() >= 10, "Expected mixin JSON packages to be discovered, found " + mixinPackages.size());

        final List<String> violations = findViolations(allClasses, mixinClasses, mixinPackages, mixinPlugins);
        assertTrue(
            violations.isEmpty(),
            "Found forbidden runtime bytecode references to @Mixin or mixin-package classes:\n  - "
                + String.join("\n  - ", violations)
        );
    }

    @Test
    void scannerDetectsCrossMixinSelfCastAnonymousInnerAndBridgeViolations() {
        final Set<String> mixinClasses = new TreeSet<>();
        mixinClasses.add("example/mixin/MixinAlpha");
        mixinClasses.add("example/mixin/MixinBeta");

        final Set<String> mixinPackages = new TreeSet<>();
        mixinPackages.add("example/mixin/");

        final Set<String> mixinPlugins = new TreeSet<>();
        mixinPlugins.add("example/mixin/ExampleMixinPlugin");

        // 1. Cross-mixin static invoke + CHECKCAST (e.g. MixinCraftingRecipeMemory -> MixinMemorizedRecipe)
        final ClassNode crossMixin = newMixinClassNode("example/mixin/MixinAlpha");
        final MethodNode crossMethod = new MethodNode(Opcodes.ACC_PRIVATE, "cross", "()V", null, null);
        crossMethod.instructions.add(new MethodInsnNode(
            Opcodes.INVOKESTATIC, "example/mixin/MixinBeta", "create", "()Ljava/lang/Object;", false
        ));
        crossMethod.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, "example/mixin/MixinBeta"));
        crossMixin.methods.add(crossMethod);

        // 2. Self-mixin return type + CHECKCAST (e.g. MixinCraftingRecipeMemory.owner() -> MixinCraftingRecipeMemory)
        final MethodNode selfCastMethod = new MethodNode(
            Opcodes.ACC_PRIVATE, "owner", "()Lexample/mixin/MixinAlpha;", null, null
        );
        selfCastMethod.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, "example/mixin/MixinAlpha"));
        crossMixin.methods.add(selfCastMethod);

        // 3. Anonymous inner class placed inside mixin package (e.g. MixinMetaTileEntityWorkbench$1)
        final ClassNode anonInner = new ClassNode(Opcodes.ASM9);
        anonInner.name = "example/mixin/MixinAlpha$1";
        anonInner.superName = "java/lang/Object";

        // 4. Bridge helper referencing a @Mixin class
        final ClassNode badBridge = new ClassNode(Opcodes.ASM9);
        badBridge.name = "example/bridge/BadHelper";
        badBridge.superName = "java/lang/Object";
        final MethodNode helperMethod = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "check", "(Ljava/lang/Object;)Z", null, null);
        helperMethod.instructions.add(new TypeInsnNode(Opcodes.INSTANCEOF, "example/mixin/MixinAlpha"));
        badBridge.methods.add(helperMethod);

        // 5. Clean mixin doing normal self this.field / this.method() access (remapped by SpongeMixin)
        final ClassNode cleanMixin = newMixinClassNode("example/mixin/MixinBeta");
        final MethodNode cleanMethod = new MethodNode(Opcodes.ACC_PRIVATE, "clean", "()V", null, null);
        cleanMethod.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, "example/mixin/MixinBeta", "counter", "I"));
        cleanMethod.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "example/mixin/MixinBeta", "helper", "()V", false));
        cleanMixin.methods.add(cleanMethod);

        // 6. MixinPlugin (explicitly exempt)
        final ClassNode plugin = new ClassNode(Opcodes.ASM9);
        plugin.name = "example/mixin/ExampleMixinPlugin";
        plugin.superName = "java/lang/Object";

        final Map<String, ClassNode> map = new TreeMap<>();
        map.put(crossMixin.name, crossMixin);
        map.put(anonInner.name, anonInner);
        map.put(badBridge.name, badBridge);
        map.put(cleanMixin.name, cleanMixin);
        map.put(plugin.name, plugin);

        final List<String> violations = findViolations(map, mixinClasses, mixinPackages, mixinPlugins);

        assertTrue(containsSubstring(violations, "MixinAlpha$1"), "Must flag anonymous inner class in mixin package: " + violations);
        assertTrue(containsSubstring(violations, "MixinBeta"), "Must flag cross-mixin reference: " + violations);
        assertTrue(containsSubstring(violations, "owner()Lexample/mixin/MixinAlpha;"), "Must flag self-mixin return descriptor: " + violations);
        assertTrue(containsSubstring(violations, "CHECKCAST -> example/mixin/MixinAlpha"), "Must flag self-mixin CHECKCAST: " + violations);
        assertTrue(containsSubstring(violations, "example/bridge/BadHelper"), "Must flag bridge referencing @Mixin: " + violations);
        assertFalse(containsSubstring(violations, "example/mixin/MixinBeta:"), "Clean self field/method owner access must be allowed: " + violations);
        assertFalse(containsSubstring(violations, "ExampleMixinPlugin"), "Mixin plugin must be exempt: " + violations);
    }

    private static ClassNode newMixinClassNode(final String internalName) {
        final ClassNode cn = new ClassNode(Opcodes.ASM9);
        cn.name = internalName;
        cn.superName = "java/lang/Object";
        cn.invisibleAnnotations = new ArrayList<>();
        cn.invisibleAnnotations.add(new AnnotationNode(MIXIN_ANNOTATION_DESC));
        return cn;
    }

    private static boolean containsSubstring(final List<String> items, final String needle) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static File resolveProductionClassesRoot() throws URISyntaxException {
        final URL location = AppCompatLoadingPlugin.class.getProtectionDomain().getCodeSource().getLocation();
        assertNotNull(location, "Could not locate AppCompatLoadingPlugin code source");
        return new File(location.toURI());
    }

    private static void scanDirectory(
        final File dir,
        final String relPrefix,
        final Map<String, ClassNode> allClasses,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins
    ) throws IOException {
        final File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            final File child = children[i];
            final String relName = relPrefix.isEmpty() ? child.getName() : relPrefix + "/" + child.getName();
            if (child.isDirectory()) {
                scanDirectory(child, relName, allClasses, mixinClasses, mixinPackages, mixinPlugins);
            } else if (relName.endsWith(".class")) {
                try (InputStream in = new FileInputStream(child)) {
                    recordClass(in, allClasses, mixinClasses);
                }
            } else if (isMixinConfigJson(relName)) {
                try (InputStream in = new FileInputStream(child)) {
                    recordMixinConfig(in, mixinPackages, mixinPlugins);
                }
            }
        }
    }

    private static void scanJar(
        final File jarFile,
        final Map<String, ClassNode> allClasses,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins
    ) throws IOException {
        try (JarFile jf = new JarFile(jarFile)) {
            final Enumeration<JarEntry> entries = jf.entries();
            while (entries.hasMoreElements()) {
                final JarEntry entry = entries.nextElement();
                final String name = entry.getName();
                if (name.endsWith(".class")) {
                    try (InputStream in = jf.getInputStream(entry)) {
                        recordClass(in, allClasses, mixinClasses);
                    }
                } else if (isMixinConfigJson(name)) {
                    try (InputStream in = jf.getInputStream(entry)) {
                        recordMixinConfig(in, mixinPackages, mixinPlugins);
                    }
                }
            }
        }
    }

    private static boolean isMixinConfigJson(final String name) {
        return name.endsWith(".mixin.json") || (name.contains("mixins.") && name.endsWith(".json"));
    }

    private static void recordClass(
        final InputStream in,
        final Map<String, ClassNode> allClasses,
        final Set<String> mixinClasses
    ) throws IOException {
        final ClassReader reader = new ClassReader(in);
        final ClassNode cn = new ClassNode(Opcodes.ASM9);
        reader.accept(cn, 0);
        allClasses.put(cn.name, cn);
        if (hasMixinAnnotation(cn)) {
            mixinClasses.add(cn.name);
        }
    }

    @SuppressWarnings("deprecation")
    private static void recordMixinConfig(
        final InputStream in,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins
    ) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            final JsonObject obj = new JsonParser().parse(reader).getAsJsonObject();
            final JsonElement pkg = obj.get("package");
            if (pkg != null && pkg.isJsonPrimitive()) {
                mixinPackages.add(pkg.getAsString().replace('.', '/') + "/");
            }
            final JsonElement plugin = obj.get("plugin");
            if (plugin != null && plugin.isJsonPrimitive()) {
                mixinPlugins.add(plugin.getAsString().replace('.', '/'));
            }
        }
    }

    private static boolean hasMixinAnnotation(final ClassNode cn) {
        if (cn.invisibleAnnotations != null) {
            for (int i = 0; i < cn.invisibleAnnotations.size(); i++) {
                if (MIXIN_ANNOTATION_DESC.equals(cn.invisibleAnnotations.get(i).desc)) {
                    return true;
                }
            }
        }
        if (cn.visibleAnnotations != null) {
            for (int i = 0; i < cn.visibleAnnotations.size(); i++) {
                if (MIXIN_ANNOTATION_DESC.equals(cn.visibleAnnotations.get(i).desc)) {
                    return true;
                }
            }
        }
        return false;
    }

    static List<String> findViolations(
        final Map<String, ClassNode> allClasses,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins
    ) {
        final List<String> violations = new ArrayList<>();

        // 1. No non-mixin, non-plugin classes (including anonymous inner classes) may live inside any mixin package.
        for (final String className : allClasses.keySet()) {
            if (isInMixinPackage(className, mixinPackages)
                && !mixinClasses.contains(className)
                && !mixinPlugins.contains(className)) {
                violations.add("Non-mixin class inside mixin package: " + className);
            }
        }

        // 2. Scan bytecode of every non-plugin class for forbidden @Mixin / mixin-package references.
        for (final ClassNode cn : allClasses.values()) {
            if (mixinPlugins.contains(cn.name)) {
                continue;
            }
            final boolean isSelfMixin = mixinClasses.contains(cn.name);
            final List<String> classFindings = new ArrayList<>();

            checkInternalName(cn.superName, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "super", classFindings);
            if (cn.interfaces != null) {
                for (int i = 0; i < cn.interfaces.size(); i++) {
                    checkInternalName(cn.interfaces.get(i), cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "interface", classFindings);
                }
            }
            if (cn.fields != null) {
                for (int i = 0; i < cn.fields.size(); i++) {
                    final FieldNode fn = cn.fields.get(i);
                    checkDescriptor(fn.desc, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "field " + fn.name, classFindings);
                }
            }
            if (cn.methods != null) {
                for (int i = 0; i < cn.methods.size(); i++) {
                    final MethodNode mn = cn.methods.get(i);
                    checkMethodDescriptor(mn.desc, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + mn.desc, classFindings);
                    if (mn.instructions != null) {
                        for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                            if (insn instanceof TypeInsnNode tin) {
                                final String opName = typeOpcodeName(tin.getOpcode());
                                checkInternalName(tin.desc, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " " + opName, classFindings);
                            } else if (insn instanceof MultiANewArrayInsnNode man) {
                                checkDescriptor(man.desc, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " MULTIANEWARRAY", classFindings);
                            } else if (insn instanceof FieldInsnNode fin) {
                                checkInternalName(fin.owner, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, true, "method " + mn.name + " field owner " + fin.name, classFindings);
                                checkDescriptor(fin.desc, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " field desc " + fin.name, classFindings);
                            } else if (insn instanceof MethodInsnNode min) {
                                checkInternalName(min.owner, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, true, "method " + mn.name + " call owner " + min.name, classFindings);
                                checkMethodDescriptor(min.desc, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " call desc " + min.owner + "." + min.name, classFindings);
                            } else if (insn instanceof LdcInsnNode ldc) {
                                if (ldc.cst instanceof Type t) {
                                    checkAsmType(t, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " LDC", classFindings);
                                }
                            } else if (insn instanceof InvokeDynamicInsnNode indy) {
                                final Type indyType = Type.getMethodType(indy.desc);
                                checkAsmType(indyType.getReturnType(), cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " indy ret " + indy.name, classFindings);
                                final Type[] indyArgs = indyType.getArgumentTypes();
                                for (int a = 0; a < indyArgs.length; a++) {
                                    checkAsmType(indyArgs[a], cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, true, "method " + mn.name + " indy arg " + indy.name, classFindings);
                                }
                                if (indy.bsmArgs != null) {
                                    for (int b = 0; b < indy.bsmArgs.length; b++) {
                                        final Object arg = indy.bsmArgs[b];
                                        if (arg instanceof Type t) {
                                            checkAsmType(t, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " indy bsmArg Type", classFindings);
                                        } else if (arg instanceof Handle h) {
                                            checkInternalName(h.getOwner(), cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, true, "method " + mn.name + " indy handle owner " + h.getName(), classFindings);
                                            if (h.getDesc().startsWith("(")) {
                                                checkMethodDescriptor(h.getDesc(), cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " indy handle desc " + h.getName(), classFindings);
                                            } else {
                                                checkDescriptor(h.getDesc(), cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " indy handle field desc " + h.getName(), classFindings);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (mn.tryCatchBlocks != null) {
                        for (int t = 0; t < mn.tryCatchBlocks.size(); t++) {
                            final TryCatchBlockNode tcb = mn.tryCatchBlocks.get(t);
                            if (tcb.type != null) {
                                checkInternalName(tcb.type, cn.name, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, false, "method " + mn.name + " tryCatch", classFindings);
                            }
                        }
                    }
                }
            }

            for (int f = 0; f < classFindings.size(); f++) {
                violations.add(cn.name + ": " + classFindings.get(f));
            }
        }

        Collections.sort(violations);
        return violations;
    }

    private static String typeOpcodeName(final int opcode) {
        if (opcode == Opcodes.NEW) {
            return "NEW";
        }
        if (opcode == Opcodes.ANEWARRAY) {
            return "ANEWARRAY";
        }
        if (opcode == Opcodes.CHECKCAST) {
            return "CHECKCAST";
        }
        if (opcode == Opcodes.INSTANCEOF) {
            return "INSTANCEOF";
        }
        return "TYPE_OP_" + opcode;
    }

    private static boolean isInMixinPackage(final String internalName, final Set<String> mixinPackages) {
        for (final String pkg : mixinPackages) {
            if (internalName.startsWith(pkg)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isForbidden(
        final String targetInternalName,
        final String currentClass,
        final boolean isSelfMixin,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins,
        final boolean allowSelfOwner
    ) {
        if (targetInternalName == null || mixinPlugins.contains(targetInternalName)) {
            return false;
        }
        if (allowSelfOwner && isSelfMixin && targetInternalName.equals(currentClass)) {
            return false;
        }
        return mixinClasses.contains(targetInternalName) || isInMixinPackage(targetInternalName, mixinPackages);
    }

    private static void checkInternalName(
        final String raw,
        final String currentClass,
        final boolean isSelfMixin,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins,
        final boolean allowSelfOwner,
        final String where,
        final List<String> findings
    ) {
        if (raw == null) {
            return;
        }
        if (raw.startsWith("[") || (raw.startsWith("L") && raw.endsWith(";"))) {
            checkAsmType(Type.getType(raw), currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner, where, findings);
            return;
        }
        if (isForbidden(raw, currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner)) {
            findings.add(where + " -> " + raw);
        }
    }

    private static void checkDescriptor(
        final String desc,
        final String currentClass,
        final boolean isSelfMixin,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins,
        final boolean allowSelfOwner,
        final String where,
        final List<String> findings
    ) {
        if (desc == null) {
            return;
        }
        checkAsmType(Type.getType(desc), currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner, where, findings);
    }

    private static void checkMethodDescriptor(
        final String desc,
        final String currentClass,
        final boolean isSelfMixin,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins,
        final boolean allowSelfOwner,
        final String where,
        final List<String> findings
    ) {
        if (desc == null) {
            return;
        }
        final Type mt = Type.getMethodType(desc);
        checkAsmType(mt.getReturnType(), currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner, where + " [ret]", findings);
        final Type[] args = mt.getArgumentTypes();
        for (int i = 0; i < args.length; i++) {
            checkAsmType(args[i], currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner, where + " [arg]", findings);
        }
    }

    private static void checkAsmType(
        final Type type,
        final String currentClass,
        final boolean isSelfMixin,
        final Set<String> mixinClasses,
        final Set<String> mixinPackages,
        final Set<String> mixinPlugins,
        final boolean allowSelfOwner,
        final String where,
        final List<String> findings
    ) {
        if (type == null) {
            return;
        }
        if (type.getSort() == Type.ARRAY) {
            checkAsmType(type.getElementType(), currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner, where, findings);
        } else if (type.getSort() == Type.OBJECT) {
            final String internal = type.getInternalName();
            if (isForbidden(internal, currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner)) {
                findings.add(where + " -> " + internal);
            }
        } else if (type.getSort() == Type.METHOD) {
            checkMethodDescriptor(type.getDescriptor(), currentClass, isSelfMixin, mixinClasses, mixinPackages, mixinPlugins, allowSelfOwner, where, findings);
        }
    }
}
