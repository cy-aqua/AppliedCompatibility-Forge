package github.formlessdragon.appcompat.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;

/**
 * Retargets GTLiteCore's {@code FlintAndSteelToolBehavior} legacy AE2 Tiny TNT ignition check from
 * {@code appeng/block/misc/BlockTinyTNT} to Supergiant AE2's {@code ae2/block/misc/TinyTNTBlock}.
 * <p>
 * In GTLiteCore, {@code FlintAndSteelToolBehavior.onItemUseFirst} checks
 * {@code Mods.AppliedEnergistics2.isLoaded() && block instanceof appeng.block.misc.BlockTinyTNT}
 * and calls {@code startFuse(World, BlockPos, EntityLivingBase)}. Because Supergiant AE2 places
 * {@code ae2.block.misc.TinyTNTBlock} in the world, retargeting those bytecode instructions ensures
 * both normal Flint and Steel usage (no {@code NoClassDefFoundError}) and igniting Supergiant's
 * {@code TinyTNTBlock} work cleanly on both physical client and dedicated server.
 * <p>
 * Contains zero hard references to GTLiteCore or client-only classes, and is an immediate O(1)
 * no-op for every other class or when GTLiteCore is absent.
 */
public final class LegacyTinyTntTransformer implements IClassTransformer {

    private static final Logger LOGGER = LogManager.getLogger("AppliedCompatibility");

    public static final String TARGET_CLASS =
        "gregtechlite.gtlitecore.common.item.behavior.FlintAndSteelToolBehavior";
    static final String LEGACY_TINY_TNT_INTERNAL = "appeng/block/misc/BlockTinyTNT";
    static final String SUPERGIANT_TINY_TNT_INTERNAL = "ae2/block/misc/TinyTNTBlock";
    static final String SUPERGIANT_TINY_TNT_RESOURCE = SUPERGIANT_TINY_TNT_INTERNAL + ".class";
    static final String START_FUSE_NAME = "startFuse";
    static final String START_FUSE_DESC =
        "(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/entity/EntityLivingBase;)V";

    private static final byte[] LEGACY_TINY_TNT_QUICKSCAN =
        LEGACY_TINY_TNT_INTERNAL.getBytes(StandardCharsets.UTF_8);

    private final BooleanSupplier enabledCheck;

    public LegacyTinyTntTransformer() {
        this(LegacyTinyTntTransformer::isSupergiantTinyTntAvailable);
    }

    LegacyTinyTntTransformer(final boolean enabled) {
        this(() -> enabled);
    }

    LegacyTinyTntTransformer(final BooleanSupplier enabledCheck) {
        this.enabledCheck = enabledCheck;
    }

    private static boolean isSupergiantTinyTntAvailable() {
        final ClassLoader ownLoader = LegacyTinyTntTransformer.class.getClassLoader();
        if (isSupergiantTinyTntPresent(ownLoader)) {
            return true;
        }
        final ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        return contextLoader != ownLoader && isSupergiantTinyTntPresent(contextLoader);
    }

    static boolean isSupergiantTinyTntPresent(@Nullable final ClassLoader loader) {
        if (loader == null) {
            return false;
        }
        return loader.getResource(SUPERGIANT_TINY_TNT_RESOURCE) != null;
    }

    @Override
    public byte[] transform(@Nullable final String name,
                            @Nullable final String transformedName,
                            @Nullable final byte[] basicClass) {
        final String className = transformedName != null ? transformedName : name;
        if (!TARGET_CLASS.equals(className)) {
            return basicClass;
        }
        if (!enabledCheck.getAsBoolean()) {
            return basicClass;
        }
        return patchFlintAndSteelBehavior(className, basicClass);
    }

    /**
     * Rewrites {@code instanceof}, {@code checkcast}, and {@code startFuse} virtual calls on
     * {@code appeng/block/misc/BlockTinyTNT} inside {@link #TARGET_CLASS} to target
     * {@code ae2/block/misc/TinyTNTBlock}.
     */
    public static byte[] patchFlintAndSteelBehavior(@Nullable final String className,
                                                    @Nullable final byte[] bytecode) {
        if (bytecode == null || bytecode.length < 10 || !TARGET_CLASS.equals(className)) {
            return bytecode;
        }
        if (!containsSubarray(bytecode, LEGACY_TINY_TNT_QUICKSCAN)) {
            return bytecode;
        }

        try {
            final ClassReader reader = new ClassReader(bytecode);
            final ClassWriter writer = new ClassWriter(reader, 0);
            final int[] rewrittenCount = new int[] { 0 };
            final ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(final int access,
                                                 final String methodName,
                                                 final String descriptor,
                                                 final String signature,
                                                 final String[] exceptions) {
                    final MethodVisitor delegate =
                        super.visitMethod(access, methodName, descriptor, signature, exceptions);
                    if (delegate == null) {
                        return null;
                    }
                    return new MethodVisitor(Opcodes.ASM9, delegate) {
                        @Override
                        public void visitTypeInsn(final int opcode, final String type) {
                            if ((opcode == Opcodes.INSTANCEOF || opcode == Opcodes.CHECKCAST)
                                && LEGACY_TINY_TNT_INTERNAL.equals(type)) {
                                rewrittenCount[0]++;
                                super.visitTypeInsn(opcode, SUPERGIANT_TINY_TNT_INTERNAL);
                                return;
                            }
                            super.visitTypeInsn(opcode, type);
                        }

                        @Override
                        public void visitMethodInsn(final int opcode,
                                                    final String owner,
                                                    final String name,
                                                    final String desc,
                                                    final boolean isInterface) {
                            if (opcode == Opcodes.INVOKEVIRTUAL
                                && !isInterface
                                && LEGACY_TINY_TNT_INTERNAL.equals(owner)
                                && START_FUSE_NAME.equals(name)
                                && START_FUSE_DESC.equals(desc)) {
                                rewrittenCount[0]++;
                                super.visitMethodInsn(
                                    opcode,
                                    SUPERGIANT_TINY_TNT_INTERNAL,
                                    name,
                                    desc,
                                    false
                                );
                                return;
                            }
                            super.visitMethodInsn(opcode, owner, name, desc, isInterface);
                        }
                    };
                }
            };
            reader.accept(visitor, 0);
            if (rewrittenCount[0] == 0) {
                return bytecode;
            }
            LOGGER.debug(
                "Retargeted {} legacy BlockTinyTNT instruction(s) in {} to {}",
                rewrittenCount[0],
                className,
                SUPERGIANT_TINY_TNT_INTERNAL
            );
            return writer.toByteArray();
        } catch (RuntimeException e) {
            LOGGER.warn("Skipping legacy BlockTinyTNT patch for {} due to ASM error", className, e);
            return bytecode;
        }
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
