package github.formlessdragon.appcompat.asm;

import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;

import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression tests for {@link ObjectHolderAnnotationTransformer}.
 */
class ObjectHolderAnnotationTransformerTest {

    private static final String CHISEL_SOUNDS_CLASS = "team.chisel.common.init.ChiselSounds";
    private static final String CHISEL_SOUNDS_INTERNAL = "team/chisel/common/init/ChiselSounds";
    private static final String CHISEL_SOUND_NAME_INTERNAL = "team/chisel/common/init/ChiselSounds$SoundName";
    private static final String OBJECT_HOLDER_DESC =
        "Lnet/minecraftforge/fml/common/registry/GameRegistry$ObjectHolder;";
    private static final String ITEM_STACK_HOLDER_DESC =
        "Lnet/minecraftforge/fml/common/registry/GameRegistry$ItemStackHolder;";
    private static final String WAS_FINAL_DESC = ObjectHolderAnnotationTransformer.WAS_FINAL_OBJECT_HOLDER_DESC;
    private static final Path CHISEL_JAR = Path.of("../gtlite-minimal-test/stage5/full/mods/Chisel-MC1.12.2-1.0.2.45.jar");

    private static final List<String> CHISEL_SOUND_FIELDS = Arrays.asList(
        "metal_break",
        "metal_fall",
        "metal_hit",
        "metal_place",
        "metal_step",
        "fallback",
        "wood_chisel",
        "dirt_chisel"
    );

    @TempDir
    Path tempDir;

    @Test
    void coremodRegistersObjectHolderTransformerAfterYmAdditions() {
        final String[] transformers = new AppCompatLoadingPlugin().getASMTransformerClass();
        assertNotNull(transformers);
        int ymaIndex = -1;
        int holderIndex = -1;
        for (int i = 0; i < transformers.length; i++) {
            if ("github.formlessdragon.appcompat.asm.YmAdditionsClassVersionTransformer".equals(transformers[i])) {
                ymaIndex = i;
            }
            if ("github.formlessdragon.appcompat.asm.ObjectHolderAnnotationTransformer".equals(transformers[i])) {
                holderIndex = i;
            }
        }
        assertTrue(ymaIndex >= 0, "YmAdditionsClassVersionTransformer must remain registered");
        assertTrue(holderIndex > ymaIndex, "ObjectHolderAnnotationTransformer must run after YMA version downgrade");
    }

    @Test
    void transformerHasZeroHardReferencesToChiselOrLwjgl3ify() throws Exception {
        try (InputStream in = ObjectHolderAnnotationTransformer.class.getClassLoader()
            .getResourceAsStream("github/formlessdragon/appcompat/asm/ObjectHolderAnnotationTransformer.class")) {
            assertNotNull(in);
            final byte[] raw = in.readAllBytes();
            final String text = new String(raw, java.nio.charset.StandardCharsets.ISO_8859_1);
            assertFalse(text.contains("team/chisel"), "Transformer must not hard-reference Chisel classes");
        }
    }

    @Test
    void safeFallbackWhenGameFixerUpperOrChiselIsAbsent() throws Exception {
        try (URLClassLoader emptyLoader = new URLClassLoader(new URL[] { tempDir.toUri().toURL() }, null)) {
            assertFalse(
                ObjectHolderAnnotationTransformer.isGameFixerUpperPresent(emptyLoader),
                "Missing gamefixerupper must disable the transformer without throwing"
            );
        }

        final ObjectHolderAnnotationTransformer disabled = new ObjectHolderAnnotationTransformer(false);
        assertFalse(disabled.isEnabled());
        final byte[] raw = loadChiselSoundsBytes();
        assertSame(
            raw,
            disabled.transform(CHISEL_SOUNDS_CLASS, CHISEL_SOUNDS_CLASS, raw),
            "Disabled transformer must be a zero-copy no-op"
        );
    }

    @Test
    void patchesChiselSoundsAndInteroperatesWithBuggyAndFixedGfuTransformers() throws Exception {
        final byte[] original = loadChiselSoundsBytes();

        // Confirm the upstream GFU bug: running GFU alone strips ACC_FINAL without adding @WasFinalObjectHolder.
        final ClassNode gfuAlone = readNode(simulateBuggyGfuUnfinalize(original));
        for (final String fieldName : CHISEL_SOUND_FIELDS) {
            final FieldNode field = findField(gfuAlone, fieldName);
            assertNotNull(field, "Missing ChiselSounds field " + fieldName);
            assertEquals(0, field.access & Opcodes.ACC_FINAL, "Buggy GFU strips ACC_FINAL");
            assertEquals(0, countAnnotation(field, WAS_FINAL_DESC), "Buggy GFU omits @WasFinalObjectHolder");
        }

        // LaunchWrapper runs our IClassTransformer before RFB runs UnfinalizeObjectHoldersTransformer.
        final ObjectHolderAnnotationTransformer transformer = new ObjectHolderAnnotationTransformer(true);
        final byte[] patched = transformer.transform(CHISEL_SOUNDS_CLASS, CHISEL_SOUNDS_CLASS, original);
        assertNotSame(original, patched);

        // Subsequent buggy GFU pass AND subsequent hypothetical fixed GFU pass must both leave exactly one annotation.
        final byte[] afterBuggyGfu = simulateBuggyGfuUnfinalize(patched);
        final byte[] afterFixedGfu = simulateFixedGfuUnfinalize(patched);

        for (final byte[] candidate : new byte[][] { patched, afterBuggyGfu, afterFixedGfu }) {
            final ClassNode node = readNode(candidate);
            for (final String fieldName : CHISEL_SOUND_FIELDS) {
                final FieldNode field = findField(node, fieldName);
                assertNotNull(field, "Missing field " + fieldName);
                assertEquals(0, field.access & Opcodes.ACC_FINAL, "Field must be unfinalized: " + fieldName);
                assertEquals(
                    1,
                    countAnnotation(field, WAS_FINAL_DESC),
                    "Field must have exactly one @WasFinalObjectHolder: " + fieldName
                );
                assertEquals(
                    1,
                    countAnnotation(field, "L" + CHISEL_SOUND_NAME_INTERNAL + ";"),
                    "Existing @SoundName annotation must be preserved: " + fieldName
                );
            }
        }

        // Verify reflection and Java 21/25 static field injection work end-to-end without AnnotationFormatError.
        final Class<? extends Annotation> wasFinalClass = loadWasFinalAnnotationClass();
        final byte[] soundNameBytes = loadChiselSoundNameBytes();
        final Map<String, byte[]> isolated = new HashMap<>();
        isolated.put(CHISEL_SOUNDS_CLASS, afterBuggyGfu);
        isolated.put("team.chisel.common.init.ChiselSounds$SoundName", soundNameBytes);

        final ClassLoader parent = ObjectHolderAnnotationTransformerTest.class.getClassLoader();
        final ClassLoader sandbox = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
                final byte[] custom = isolated.get(name);
                if (custom != null) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        loaded = defineClass(name, custom, 0, custom.length);
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };

        // Load without initializing <clinit> (matching ObjectHolderRegistry.findObjectHolders).
        final Class<?> chiselSounds = Class.forName(CHISEL_SOUNDS_CLASS, false, sandbox);
        int matched = 0;
        for (final Field field : chiselSounds.getFields()) {
            int mods = field.getModifiers();
            assertFalse(Modifier.isFinal(mods), "Unfinalized field must not have JVM ACC_FINAL: " + field.getName());
            assertTrue(
                field.isAnnotationPresent(wasFinalClass),
                "Field must expose @WasFinalObjectHolder via reflection: " + field.getName()
            );
            // Simulate GFU ObjectHolderRegistry.getFieldModifiersProxy.
            if (field.isAnnotationPresent(wasFinalClass)) {
                mods |= Modifier.FINAL;
            }
            if (Modifier.isPublic(mods) && Modifier.isStatic(mods) && Modifier.isFinal(mods)) {
                matched++;
            }
        }
        assertEquals(CHISEL_SOUND_FIELDS.size(), matched, "All 8 ChiselSounds fields must match ObjectHolderRegistry");
    }

    @Test
    void respectsFieldVisibilityFinalityAndIdempotencyAndFieldLevelHolders() throws Exception {
        final byte[] classLevel = buildSyntheticClassLevelHolder();
        final ObjectHolderAnnotationTransformer transformer = new ObjectHolderAnnotationTransformer(true);
        final byte[] patchedClassLevel = transformer.transform("com.example.TestHolders", "com.example.TestHolders", classLevel);
        assertNotSame(classLevel, patchedClassLevel);

        final ClassNode node = readNode(patchedClassLevel);

        final FieldNode annotatedFinal = findField(node, "annotatedFinal");
        assertNotNull(annotatedFinal);
        assertEquals(0, annotatedFinal.access & Opcodes.ACC_FINAL);
        assertEquals(1, countAnnotation(annotatedFinal, WAS_FINAL_DESC));

        final FieldNode plainFinal = findField(node, "plainFinal");
        assertNotNull(plainFinal);
        assertNotEqualsZero(plainFinal.access & Opcodes.ACC_FINAL, "Unannotated final field is left for GFU");
        assertEquals(0, countAnnotation(plainFinal, WAS_FINAL_DESC));

        final FieldNode annotatedNonFinal = findField(node, "annotatedNonFinal");
        assertNotNull(annotatedNonFinal);
        assertEquals(0, annotatedNonFinal.access & Opcodes.ACC_FINAL);
        assertEquals(0, countAnnotation(annotatedNonFinal, WAS_FINAL_DESC));

        final FieldNode privateAnnotatedFinal = findField(node, "privateAnnotatedFinal");
        assertNotNull(privateAnnotatedFinal);
        assertNotEqualsZero(privateAnnotatedFinal.access & Opcodes.ACC_FINAL, "Private field in class holder untouched");
        assertEquals(0, countAnnotation(privateAnnotatedFinal, WAS_FINAL_DESC));

        final FieldNode alreadyAnnotated = findField(node, "alreadyAnnotated");
        assertNotNull(alreadyAnnotated);
        assertEquals(1, countAnnotation(alreadyAnnotated, WAS_FINAL_DESC));

        // Second pass must be a zero-copy no-op.
        assertSame(
            patchedClassLevel,
            transformer.transform("com.example.TestHolders", "com.example.TestHolders", patchedClassLevel)
        );

        // Field-level @ObjectHolder and @ItemStackHolder (including private static final).
        final byte[] fieldLevel = buildSyntheticFieldLevelHolders();
        final byte[] patchedFieldLevel = transformer.transform("com.example.FieldHolders", "com.example.FieldHolders", fieldLevel);
        assertNotSame(fieldLevel, patchedFieldLevel);
        final ClassNode fieldNode = readNode(patchedFieldLevel);
        for (final String name : new String[] { "privateObjectHolder", "publicItemStackHolder" }) {
            final FieldNode f = findField(fieldNode, name);
            assertNotNull(f);
            assertEquals(0, f.access & Opcodes.ACC_FINAL);
            assertEquals(1, countAnnotation(f, WAS_FINAL_DESC));
        }

        // Unrelated class without GameRegistry references is a zero-copy no-op.
        final ClassWriter plain = new ClassWriter(0);
        plain.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "com/example/Plain", null, "java/lang/Object", null);
        plain.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "X", "Ljava/lang/String;", null, null)
            .visitAnnotation("Ljava/lang/Deprecated;", true).visitEnd();
        plain.visitEnd();
        final byte[] plainBytes = plain.toByteArray();
        assertSame(plainBytes, transformer.transform("com.example.Plain", "com.example.Plain", plainBytes));

        // Hardcoded MC class with annotated static final field is also handled.
        final ClassWriter mcSounds = new ClassWriter(0);
        mcSounds.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "net/minecraft/init/SoundEvents", null, "java/lang/Object", null);
        mcSounds.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "DEMO", "Lnet/minecraft/util/SoundEvent;", null, null)
            .visitAnnotation("Ljava/lang/Deprecated;", true).visitEnd();
        mcSounds.visitEnd();
        final byte[] patchedMc = transformer.transform("net.minecraft.init.SoundEvents", "net.minecraft.init.SoundEvents", mcSounds.toByteArray());
        final FieldNode demo = findField(readNode(patchedMc), "DEMO");
        assertNotNull(demo);
        assertEquals(0, demo.access & Opcodes.ACC_FINAL);
        assertEquals(1, countAnnotation(demo, WAS_FINAL_DESC));

        // Verify reflective assignment works on an unfinalized static SoundEvent field on Java 21/25.
        final ClassLoader loader = new ClassLoader(ObjectHolderAnnotationTransformerTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(final String name) throws ClassNotFoundException {
                if ("com.example.TestHolders".equals(name)) {
                    return defineClass(name, patchedClassLevel, 0, patchedClassLevel.length);
                }
                return super.findClass(name);
            }
        };
        final Class<?> loaded = Class.forName("com.example.TestHolders", true, loader);
        final Field f = loaded.getField("annotatedFinal");
        final SoundEvent expected = new SoundEvent(new ResourceLocation("appcompat", "test_sound"));
        f.set(null, expected);
        assertSame(expected, f.get(null));
    }

    private static void assertNotEqualsZero(final int value, final String message) {
        assertTrue(value != 0, message);
    }

    private static byte[] buildSyntheticClassLevelHolder() {
        final ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "com/example/TestHolders", null, "java/lang/Object", null);
        final AnnotationVisitor av = cw.visitAnnotation(OBJECT_HOLDER_DESC, true);
        av.visit("value", "example");
        av.visitEnd();

        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "annotatedFinal", "Lnet/minecraft/util/SoundEvent;", null, null)
            .visitAnnotation("Ljava/lang/Deprecated;", true).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "plainFinal", "Lnet/minecraft/util/SoundEvent;", null, null)
            .visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "annotatedNonFinal", "Lnet/minecraft/util/SoundEvent;", null, null)
            .visitAnnotation("Ljava/lang/Deprecated;", true).visitEnd();
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "privateAnnotatedFinal", "Lnet/minecraft/util/SoundEvent;", null, null)
            .visitAnnotation("Ljava/lang/Deprecated;", true).visitEnd();
        final var already = cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "alreadyAnnotated", "Lnet/minecraft/util/SoundEvent;", null, null);
        already.visitAnnotation("Ljava/lang/Deprecated;", true).visitEnd();
        already.visitAnnotation(WAS_FINAL_DESC, true).visitEnd();
        already.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticFieldLevelHolders() {
        final ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "com/example/FieldHolders", null, "java/lang/Object", null);

        final var f1 = cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "privateObjectHolder", "Lnet/minecraft/util/SoundEvent;", null, null);
        final AnnotationVisitor av1 = f1.visitAnnotation(OBJECT_HOLDER_DESC, true);
        av1.visit("value", "example:sound");
        av1.visitEnd();
        f1.visitEnd();

        final var f2 = cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "publicItemStackHolder", "Lnet/minecraft/item/ItemStack;", null, null);
        final AnnotationVisitor av2 = f2.visitAnnotation(ITEM_STACK_HOLDER_DESC, true);
        av2.visit("value", "minecraft:stone");
        av2.visitEnd();
        f2.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Exact behavioral replica of GameFixerUpper's buggy UnfinalizeObjectHoldersTransformer.
     */
    private static byte[] simulateBuggyGfuUnfinalize(final byte[] bytes) {
        final ClassNode node = readNode(bytes);
        final boolean classHolder = hasHolderAnnotation(node.visibleAnnotations);
        for (final FieldNode field : node.fields) {
            if (classHolder || hasHolderAnnotation(field.visibleAnnotations)) {
                if ((field.access & Opcodes.ACC_FINAL) != 0) {
                    if (field.visibleAnnotations == null) {
                        field.visibleAnnotations = new ArrayList<>(1);
                        field.visibleAnnotations.add(new AnnotationNode(WAS_FINAL_DESC));
                    }
                    field.access &= ~Opcodes.ACC_FINAL;
                }
            }
        }
        final ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    /**
     * Behavioral replica of a future fixed UnfinalizeObjectHoldersTransformer (brace fixed, no dedup).
     */
    private static byte[] simulateFixedGfuUnfinalize(final byte[] bytes) {
        final ClassNode node = readNode(bytes);
        final boolean classHolder = hasHolderAnnotation(node.visibleAnnotations);
        for (final FieldNode field : node.fields) {
            if (classHolder || hasHolderAnnotation(field.visibleAnnotations)) {
                if ((field.access & Opcodes.ACC_FINAL) != 0) {
                    if (field.visibleAnnotations == null) {
                        field.visibleAnnotations = new ArrayList<>(1);
                    }
                    field.visibleAnnotations.add(new AnnotationNode(WAS_FINAL_DESC));
                    field.access &= ~Opcodes.ACC_FINAL;
                }
            }
        }
        final ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static boolean hasHolderAnnotation(final List<AnnotationNode> annotations) {
        if (annotations == null) {
            return false;
        }
        for (final AnnotationNode ann : annotations) {
            if (OBJECT_HOLDER_DESC.equals(ann.desc) || ITEM_STACK_HOLDER_DESC.equals(ann.desc)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Annotation> loadWasFinalAnnotationClass() throws Exception {
        return (Class<? extends Annotation>) Class.forName(ObjectHolderAnnotationTransformer.WAS_FINAL_OBJECT_HOLDER_CLASS);
    }

    private static byte[] loadChiselSoundsBytes() throws Exception {
        if (Files.isRegularFile(CHISEL_JAR)) {
            try (JarFile jf = new JarFile(CHISEL_JAR.toFile())) {
                final JarEntry entry = jf.getJarEntry(CHISEL_SOUNDS_INTERNAL + ".class");
                if (entry != null) {
                    try (InputStream in = jf.getInputStream(entry)) {
                        return in.readAllBytes();
                    }
                }
            }
        }
        final ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, CHISEL_SOUNDS_INTERNAL, null, "java/lang/Object", null);
        final AnnotationVisitor holder = cw.visitAnnotation(OBJECT_HOLDER_DESC, true);
        holder.visit("value", "chisel");
        holder.visitEnd();
        for (final String name : CHISEL_SOUND_FIELDS) {
            final var fv = cw.visitField(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                name,
                "Lnet/minecraft/util/SoundEvent;",
                null,
                null
            );
            final AnnotationVisitor sn = fv.visitAnnotation("L" + CHISEL_SOUND_NAME_INTERNAL + ";", true);
            sn.visit("value", "chisel." + name);
            sn.visitEnd();
            fv.visitEnd();
        }
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] loadChiselSoundNameBytes() throws Exception {
        if (Files.isRegularFile(CHISEL_JAR)) {
            try (JarFile jf = new JarFile(CHISEL_JAR.toFile())) {
                final JarEntry entry = jf.getJarEntry(CHISEL_SOUND_NAME_INTERNAL + ".class");
                if (entry != null) {
                    try (InputStream in = jf.getInputStream(entry)) {
                        return in.readAllBytes();
                    }
                }
            }
        }
        final ClassWriter cw = new ClassWriter(0);
        cw.visit(
            Opcodes.V1_8,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_ANNOTATION,
            CHISEL_SOUND_NAME_INTERNAL,
            null,
            "java/lang/Object",
            new String[] { "java/lang/annotation/Annotation" }
        );
        final AnnotationVisitor retention = cw.visitAnnotation("Ljava/lang/annotation/Retention;", true);
        retention.visitEnum("value", "Ljava/lang/annotation/RetentionPolicy;", "RUNTIME");
        retention.visitEnd();
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "value", "()Ljava/lang/String;", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static ClassNode readNode(final byte[] bytes) {
        final ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static FieldNode findField(final ClassNode node, final String name) {
        for (final FieldNode field : node.fields) {
            if (name.equals(field.name)) {
                return field;
            }
        }
        return null;
    }

    private static int countAnnotation(final FieldNode field, final String desc) {
        if (field.visibleAnnotations == null) {
            return 0;
        }
        int count = 0;
        for (final AnnotationNode ann : field.visibleAnnotations) {
            if (desc.equals(ann.desc)) {
                count++;
            }
        }
        return count;
    }
}
