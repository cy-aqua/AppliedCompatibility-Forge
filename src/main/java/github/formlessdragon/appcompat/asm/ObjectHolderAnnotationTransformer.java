package github.formlessdragon.appcompat.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Compensates for an upstream bug in GameFixerUpper/lwjgl3ify's
 * {@code UnfinalizeObjectHoldersTransformer}, which strips {@code ACC_FINAL} from
 * {@code @GameRegistry.ObjectHolder} / {@code @GameRegistry.ItemStackHolder} fields but only adds
 * {@code @WasFinalObjectHolder} when {@code field.visibleAnnotations == null}.
 * <p>
 * Any final holder field that already carries another runtime-visible annotation (for example
 * {@code team.chisel.common.init.ChiselSounds}'s {@code @SoundName}-annotated {@code SoundEvent}
 * fields) loses {@code ACC_FINAL} without receiving {@code @WasFinalObjectHolder}, causing Forge's
 * {@code ObjectHolderRegistry.scanClassForFields} to skip the field and leave it {@code null}.
 * <p>
 * Because LaunchWrapper runs {@link IClassTransformer}s before RetroFuturaBootstrap runs
 * {@code RfbClassTransformer}s, this transformer runs while {@code ACC_FINAL} is still intact. For
 * each qualifying static final holder field that already has a runtime-visible annotation and lacks
 * {@code @WasFinalObjectHolder}, it adds {@code @WasFinalObjectHolder} and clears {@code ACC_FINAL}
 * in one step. Clearing {@code ACC_FINAL} also ensures that neither the buggy nor a future fixed
 * {@code UnfinalizeObjectHoldersTransformer} will re-process the field or emit a duplicate
 * {@code @WasFinalObjectHolder} annotation.
 * <p>
 * Completely no-op when GameFixerUpper/lwjgl3ify is not present on the classpath, and contains zero
 * hard references to optional mod classes (such as Chisel) so environments without those mods and
 * dedicated servers stay unaffected.
 */
public final class ObjectHolderAnnotationTransformer implements IClassTransformer {

    private static final Logger LOGGER = LogManager.getLogger("AppliedCompatibility");

    static final String WAS_FINAL_OBJECT_HOLDER_CLASS = "me.eigenraven.lwjgl3ify.WasFinalObjectHolder";
    static final String WAS_FINAL_OBJECT_HOLDER_RESOURCE = "me/eigenraven/lwjgl3ify/WasFinalObjectHolder.class";
    static final String UNFINALIZE_TRANSFORMER_CLASS =
        "me.eigenraven.lwjgl3ify.rfb.transformers.UnfinalizeObjectHoldersTransformer";
    static final String UNFINALIZE_TRANSFORMER_RESOURCE =
        "me/eigenraven/lwjgl3ify/rfb/transformers/UnfinalizeObjectHoldersTransformer.class";
    static final String WAS_FINAL_OBJECT_HOLDER_DESC = "Lme/eigenraven/lwjgl3ify/WasFinalObjectHolder;";

    private static final String OBJECT_HOLDER_DESC =
        "Lnet/minecraftforge/fml/common/registry/GameRegistry$ObjectHolder;";
    private static final String ITEM_STACK_HOLDER_DESC =
        "Lnet/minecraftforge/fml/common/registry/GameRegistry$ItemStackHolder;";
    private static final String OBJECT_HOLDER_ALT_DESC =
        "Lnet/minecraftforge/fml/common/registry/GameRegistry/ObjectHolder;";
    private static final String ITEM_STACK_HOLDER_ALT_DESC =
        "Lnet/minecraftforge/fml/common/registry/GameRegistry/ItemStackHolder;";

    private static final byte[] GAME_REGISTRY_QUICKSCAN =
        "net/minecraftforge/fml/common/registry/GameRegistry".getBytes(StandardCharsets.UTF_8);

    private static final Set<String> HARDCODED_MC_CLASSES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "net.minecraft.init.Blocks",
        "net.minecraft.init.Items",
        "net.minecraft.init.MobEffects",
        "net.minecraft.init.Biomes",
        "net.minecraft.init.Enchantments",
        "net.minecraft.init.SoundEvents",
        "net.minecraft.init.PotionTypes"
    )));

    private final boolean enabled;

    public ObjectHolderAnnotationTransformer() {
        this(isGameFixerUpperPresent(ObjectHolderAnnotationTransformer.class.getClassLoader()));
    }

    ObjectHolderAnnotationTransformer(final boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    static boolean isGameFixerUpperPresent(@Nullable final ClassLoader loader) {
        if (loader == null) {
            return false;
        }
        return hasClassOnLoader(loader, WAS_FINAL_OBJECT_HOLDER_RESOURCE, WAS_FINAL_OBJECT_HOLDER_CLASS)
            && hasClassOnLoader(loader, UNFINALIZE_TRANSFORMER_RESOURCE, UNFINALIZE_TRANSFORMER_CLASS);
    }

    private static boolean hasClassOnLoader(final ClassLoader loader,
                                            final String resourcePath,
                                            final String className) {
        if (loader.getResource(resourcePath) != null) {
            return true;
        }
        try {
            Class.forName(className, false, loader);
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }

    @Override
    public byte[] transform(@Nullable final String name,
                            @Nullable final String transformedName,
                            @Nullable final byte[] basicClass) {
        if (!enabled) {
            return basicClass;
        }
        final String className = transformedName != null ? transformedName : name;
        return patchAnnotatedObjectHolders(className, basicClass);
    }

    /**
     * Scans {@code bytecode} for qualifying static final {@code @ObjectHolder}/{@code @ItemStackHolder}
     * fields that already have a runtime-visible annotation and lack {@code @WasFinalObjectHolder},
     * adding {@code @WasFinalObjectHolder} and stripping {@code ACC_FINAL} only when needed.
     */
    public static byte[] patchAnnotatedObjectHolders(@Nullable final String className,
                                                     @Nullable final byte[] bytecode) {
        if (bytecode == null || bytecode.length < 10 || className == null) {
            return bytecode;
        }
        final boolean hardcoded = HARDCODED_MC_CLASSES.contains(className);
        if (!hardcoded && !containsSubarray(bytecode, GAME_REGISTRY_QUICKSCAN)) {
            return bytecode;
        }

        try {
            final ClassReader reader = new ClassReader(bytecode);
            final Set<String> fieldsToPatch = findFieldsNeedingPatch(reader, hardcoded);
            if (fieldsToPatch.isEmpty()) {
                return bytecode;
            }

            final ClassWriter writer = new ClassWriter(reader, 0);
            final ClassVisitor patcher = new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public FieldVisitor visitField(final int access,
                                               final String fieldName,
                                               final String descriptor,
                                               final String signature,
                                               final Object value) {
                    if (!fieldsToPatch.contains(fieldKey(fieldName, descriptor))) {
                        return super.visitField(access, fieldName, descriptor, signature, value);
                    }
                    final FieldVisitor delegate =
                        super.visitField(access & ~Opcodes.ACC_FINAL, fieldName, descriptor, signature, value);
                    return new FieldVisitor(Opcodes.ASM9, delegate) {
                        @Override
                        public void visitEnd() {
                            final AnnotationVisitor av = super.visitAnnotation(WAS_FINAL_OBJECT_HOLDER_DESC, true);
                            if (av != null) {
                                av.visitEnd();
                            }
                            super.visitEnd();
                        }
                    };
                }
            };
            reader.accept(patcher, 0);
            LOGGER.debug("Annotated {} pre-annotated ObjectHolder field(s) in {}", fieldsToPatch.size(), className);
            return writer.toByteArray();
        } catch (RuntimeException e) {
            LOGGER.warn("Skipping ObjectHolder annotation patch for {} due to ASM error", className, e);
            return bytecode;
        }
    }

    private static Set<String> findFieldsNeedingPatch(final ClassReader reader, final boolean hardcoded) {
        final Set<String> fieldsToPatch = new HashSet<>();
        final boolean[] classIsHolder = new boolean[] { hardcoded };

        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public AnnotationVisitor visitAnnotation(final String descriptor, final boolean visible) {
                if (visible && isHolderAnnotation(descriptor)) {
                    classIsHolder[0] = true;
                }
                return null;
            }

            @Override
            public FieldVisitor visitField(final int access,
                                           final String fieldName,
                                           final String descriptor,
                                           final String signature,
                                           final Object value) {
                if ((access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) != (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) {
                    return null;
                }
                final boolean isPublic = (access & Opcodes.ACC_PUBLIC) != 0;
                return new FieldVisitor(Opcodes.ASM9) {
                    private boolean hasAnyVisibleAnnotation;
                    private boolean hasFieldHolderAnnotation;
                    private boolean hasWasFinalAnnotation;

                    @Override
                    public AnnotationVisitor visitAnnotation(final String annDesc, final boolean visible) {
                        if (visible) {
                            hasAnyVisibleAnnotation = true;
                            if (WAS_FINAL_OBJECT_HOLDER_DESC.equals(annDesc)) {
                                hasWasFinalAnnotation = true;
                            }
                            if (isHolderAnnotation(annDesc)) {
                                hasFieldHolderAnnotation = true;
                            }
                        }
                        return null;
                    }

                    @Override
                    public void visitEnd() {
                        final boolean qualifies = (classIsHolder[0] && isPublic) || hasFieldHolderAnnotation;
                        if (qualifies && hasAnyVisibleAnnotation && !hasWasFinalAnnotation) {
                            fieldsToPatch.add(fieldKey(fieldName, descriptor));
                        }
                    }
                };
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        return fieldsToPatch;
    }

    private static boolean isHolderAnnotation(@Nullable final String descriptor) {
        if (descriptor == null) {
            return false;
        }
        return OBJECT_HOLDER_DESC.equals(descriptor)
            || ITEM_STACK_HOLDER_DESC.equals(descriptor)
            || OBJECT_HOLDER_ALT_DESC.equals(descriptor)
            || ITEM_STACK_HOLDER_ALT_DESC.equals(descriptor);
    }

    private static String fieldKey(final String name, final String descriptor) {
        return name + ":" + descriptor;
    }

    private static boolean containsSubarray(final byte[] haystack, final byte[] needle) {
        if (needle.length == 0) {
            return true;
        }
        final int limit = haystack.length - needle.length;
        if (limit < 0) {
            return false;
        }
        final byte first = needle[0];
        for (int i = 0; i <= limit; i++) {
            if (haystack[i] != first) {
                continue;
            }
            int j = 1;
            while (j < needle.length && haystack[i + j] == needle[j]) {
                j++;
            }
            if (j == needle.length) {
                return true;
            }
        }
        return false;
    }
}
