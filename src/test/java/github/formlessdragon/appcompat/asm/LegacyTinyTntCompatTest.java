package github.formlessdragon.appcompat.asm;

import ae2.block.misc.TinyTNTBlock;
import appeng.block.misc.BlockTinyTNT;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression tests for item:142 ({@link LegacyTinyTntTransformer} and
 * {@link appeng.block.misc.BlockTinyTNT}).
 */
class LegacyTinyTntCompatTest {

    private static final String TARGET_CLASS = LegacyTinyTntTransformer.TARGET_CLASS;
    private static final String TARGET_INTERNAL = TARGET_CLASS.replace('.', '/');
    private static final String LEGACY_TINY_TNT_INTERNAL = LegacyTinyTntTransformer.LEGACY_TINY_TNT_INTERNAL;
    private static final String SUPERGIANT_TINY_TNT_INTERNAL = LegacyTinyTntTransformer.SUPERGIANT_TINY_TNT_INTERNAL;
    private static final String START_FUSE_NAME = LegacyTinyTntTransformer.START_FUSE_NAME;
    private static final String START_FUSE_DESC = LegacyTinyTntTransformer.START_FUSE_DESC;
    private static final Path GTLITECORE_JAR = Path.of("../gtlite-minimal-test/stage5/full/mods/gtlitecore-1.0.0.jar");

    @TempDir
    Path tempDir;

    @BeforeAll
    static void bootstrapMinecraft() {
        Bootstrap.register();
    }

    @Test
    void coremodRegistersLegacyTinyTntTransformerWithoutDisturbingExistingOrder() {
        final String[] transformers = new AppCompatLoadingPlugin().getASMTransformerClass();
        assertNotNull(transformers);
        int ymaIndex = -1;
        int holderIndex = -1;
        int tinyTntIndex = -1;
        for (int i = 0; i < transformers.length; i++) {
            if ("github.formlessdragon.appcompat.asm.YmAdditionsClassVersionTransformer".equals(transformers[i])) {
                ymaIndex = i;
            } else if ("github.formlessdragon.appcompat.asm.ObjectHolderAnnotationTransformer".equals(transformers[i])) {
                holderIndex = i;
            } else if ("github.formlessdragon.appcompat.asm.LegacyTinyTntTransformer".equals(transformers[i])) {
                tinyTntIndex = i;
            }
        }
        assertTrue(ymaIndex >= 0, "YmAdditionsClassVersionTransformer must remain registered");
        assertTrue(holderIndex > ymaIndex, "ObjectHolderAnnotationTransformer must remain registered after YMA");
        assertTrue(tinyTntIndex > holderIndex, "LegacyTinyTntTransformer must be registered");
    }

    @Test
    void transformerAndBridgeAreDualSideSafeWithZeroHardLinksToGtliteCore() throws Exception {
        assertNoSymbolicReferencesTo(
            "github/formlessdragon/appcompat/asm/LegacyTinyTntTransformer.class",
            "gregtechlite/",
            "net/minecraft/client/",
            "org/lwjgl/"
        );
        assertNoSymbolicReferencesTo(
            "appeng/block/misc/BlockTinyTNT.class",
            "gregtechlite/",
            "net/minecraft/client/",
            "org/lwjgl/"
        );
    }

    @Test
    void legacyBlockTinyTntBridgeExtendsSupergiantTinyTntAndExposesStartFuse() throws Exception {
        assertTrue(TinyTNTBlock.class.isAssignableFrom(BlockTinyTNT.class),
            "appeng.block.misc.BlockTinyTNT must extend ae2.block.misc.TinyTNTBlock");
        assertTrue(Block.class.isAssignableFrom(BlockTinyTNT.class),
            "appeng.block.misc.BlockTinyTNT must remain a Minecraft Block");
        assertFalse(Modifier.isFinal(BlockTinyTNT.class.getModifiers()),
            "appeng.block.misc.BlockTinyTNT should remain subclassable");

        final Constructor<BlockTinyTNT> noArg = BlockTinyTNT.class.getConstructor();
        assertTrue(Modifier.isPublic(noArg.getModifiers()));
        final Constructor<BlockTinyTNT> matArg = BlockTinyTNT.class.getConstructor(Material.class);
        assertTrue(Modifier.isPublic(matArg.getModifiers()));

        final Method startFuse = BlockTinyTNT.class.getMethod(
            START_FUSE_NAME,
            World.class,
            BlockPos.class,
            EntityLivingBase.class
        );
        assertEquals(void.class, startFuse.getReturnType());
        assertTrue(Modifier.isPublic(startFuse.getModifiers()));

        final BlockTinyTNT defaultBridge = new BlockTinyTNT();
        assertTrue(defaultBridge instanceof TinyTNTBlock);
        final BlockTinyTNT materialBridge = new BlockTinyTNT(Material.TNT);
        assertTrue(materialBridge instanceof TinyTNTBlock);
    }

    @Test
    void safeNoOpWhenSupergiantAbsentOrUnrelatedClassOrInvalidInput() throws Exception {
        try (URLClassLoader emptyLoader = new URLClassLoader(new URL[] { tempDir.toUri().toURL() }, null)) {
            assertFalse(
                LegacyTinyTntTransformer.isSupergiantTinyTntPresent(emptyLoader),
                "Missing Supergiant TinyTNTBlock must be reported cleanly without throwing"
            );
        }
        assertTrue(
            LegacyTinyTntTransformer.isSupergiantTinyTntPresent(LegacyTinyTntCompatTest.class.getClassLoader()),
            "Test classpath must expose ae2/block/misc/TinyTNTBlock.class"
        );

        final byte[] probe = buildSyntheticFlintAndSteelProbe(TARGET_INTERNAL);
        final LegacyTinyTntTransformer disabled = new LegacyTinyTntTransformer(false);
        assertSame(
            probe,
            disabled.transform(TARGET_CLASS, TARGET_CLASS, probe),
            "Disabled transformer must be a zero-copy no-op"
        );

        final LegacyTinyTntTransformer enabled = new LegacyTinyTntTransformer(true);
        assertSame(
            probe,
            enabled.transform("example.UnrelatedClass", "example.UnrelatedClass", probe),
            "Unrelated class must be a zero-copy no-op"
        );
        assertSame(
            null,
            enabled.transform(TARGET_CLASS, TARGET_CLASS, null),
            "Null bytecode must be handled safely"
        );
        final byte[] tinyBytes = new byte[] { 1, 2, 3 };
        assertSame(
            tinyBytes,
            enabled.transform(TARGET_CLASS, TARGET_CLASS, tinyBytes),
            "Too-short bytecode must be returned unchanged"
        );
    }

    @Test
    void patchesRealGtliteFlintAndSteelToolBehaviorBytecodeCleanlyAndIdempotently() throws Exception {
        final byte[] original = loadRealFlintAndSteelBytes();

        final ClassNode beforeNode = readClassNode(original);
        final MethodNode beforeMethod = findMethod(beforeNode, "onItemUseFirst");
        assertNotNull(beforeMethod, "Real FlintAndSteelToolBehavior must define onItemUseFirst");
        assertEquals(1, countTypeInsn(beforeMethod, Opcodes.INSTANCEOF, LEGACY_TINY_TNT_INTERNAL));
        assertEquals(1, countTypeInsn(beforeMethod, Opcodes.CHECKCAST, LEGACY_TINY_TNT_INTERNAL));
        assertEquals(1, countStartFuseInvoke(beforeMethod, LEGACY_TINY_TNT_INTERNAL));

        final LegacyTinyTntTransformer transformer = new LegacyTinyTntTransformer(true);
        final byte[] patched = transformer.transform(TARGET_CLASS, TARGET_CLASS, original);
        assertNotSame(original, patched, "Transformer must rewrite real FlintAndSteelToolBehavior bytecode");

        final ClassNode afterNode = readClassNode(patched);
        final MethodNode afterMethod = findMethod(afterNode, "onItemUseFirst");
        assertNotNull(afterMethod);

        // Zero legacy BlockTinyTNT instructions remain.
        assertEquals(0, countTypeInsn(afterMethod, Opcodes.INSTANCEOF, LEGACY_TINY_TNT_INTERNAL));
        assertEquals(0, countTypeInsn(afterMethod, Opcodes.CHECKCAST, LEGACY_TINY_TNT_INTERNAL));
        assertEquals(0, countStartFuseInvoke(afterMethod, LEGACY_TINY_TNT_INTERNAL));

        // Retargeted to Supergiant's ae2/block/misc/TinyTNTBlock.
        assertEquals(1, countTypeInsn(afterMethod, Opcodes.INSTANCEOF, SUPERGIANT_TINY_TNT_INTERNAL));
        assertEquals(1, countTypeInsn(afterMethod, Opcodes.CHECKCAST, SUPERGIANT_TINY_TNT_INTERNAL));
        assertEquals(1, countStartFuseInvoke(afterMethod, SUPERGIANT_TINY_TNT_INTERNAL));

        // Surrounding vanilla TNT and GT explosive branches remain intact.
        assertEquals(1, countTypeInsn(afterMethod, Opcodes.INSTANCEOF, "net/minecraft/block/BlockTNT"));
        assertEquals(1, countTypeInsn(afterMethod, Opcodes.INSTANCEOF, "gregtech/common/blocks/explosive/BlockGTExplosive"));

        // Second pass is an exact zero-copy no-op (idempotent).
        assertSame(
            patched,
            transformer.transform(TARGET_CLASS, TARGET_CLASS, patched),
            "Re-transforming already-patched bytecode must be a zero-copy no-op"
        );

        // Verify the real transformed gtlitecore class passes JVM bytecode verification/linking
        // even when appeng.block.misc.BlockTinyTNT is blocked on the ClassLoader.
        final ClassLoader verifyingLoader = new ClassLoader(LegacyTinyTntCompatTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
                if ("appeng.block.misc.BlockTinyTNT".equals(name)) {
                    throw new ClassNotFoundException("Blocked by test sandbox: " + name);
                }
                if (TARGET_CLASS.equals(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        loaded = defineClass(name, patched, 0, patched.length);
                    }
                    resolveClass(loaded);
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };
        final Class<?> verifiedBehavior = Class.forName(TARGET_CLASS, false, verifyingLoader);
        assertNotNull(verifiedBehavior.getDeclaredMethod(
            "onItemUseFirst",
            net.minecraft.entity.player.EntityPlayer.class,
            World.class,
            BlockPos.class,
            net.minecraft.util.EnumFacing.class,
            float.class,
            float.class,
            float.class,
            net.minecraft.util.EnumHand.class
        ));
    }

    @Test
    void transformedProbeHandlesNormalBlocksAndIgnitesTinyTntWithoutLoadingLegacyClass() throws Exception {
        final byte[] originalProbe = buildSyntheticFlintAndSteelProbe(TARGET_INTERNAL);
        final byte[] patchedProbe = new LegacyTinyTntTransformer(true).transform(
            TARGET_CLASS,
            TARGET_CLASS,
            originalProbe
        );
        assertNotSame(originalProbe, patchedProbe);

        // Sandbox ClassLoader that explicitly blocks appeng.block.misc.BlockTinyTNT to prove
        // the transformed FlintAndSteelToolBehavior never resolves the legacy class at runtime.
        final ClassLoader blockingLoader = new ClassLoader(LegacyTinyTntCompatTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
                if ("appeng.block.misc.BlockTinyTNT".equals(name)) {
                    throw new ClassNotFoundException("Blocked by test sandbox: " + name);
                }
                if (TARGET_CLASS.equals(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        loaded = defineClass(name, patchedProbe, 0, patchedProbe.length);
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };

        final Class<?> transformedClass = Class.forName(TARGET_CLASS, true, blockingLoader);
        final Method tryIgnite = transformedClass.getMethod(
            "tryIgnite",
            Block.class,
            World.class,
            BlockPos.class,
            EntityLivingBase.class
        );

        final BlockPos pos = new BlockPos(12, 64, -8);

        // 1. Normal block (non-TinyTNT): must NOT throw NoClassDefFoundError and must return false (place fire path).
        final Block normalBlock = new Block(Material.ROCK) {
        };
        assertEquals(Boolean.FALSE, tryIgnite.invoke(null, normalBlock, null, pos, null));

        // 2. Supergiant TinyTNTBlock: must match instanceof and invoke startFuse(world, pos, igniter).
        final RecordingTinyTntBlock supergiantTnt = new RecordingTinyTntBlock();
        assertEquals(Boolean.TRUE, tryIgnite.invoke(null, supergiantTnt, null, pos, null));
        assertEquals(1, supergiantTnt.fuseCalls);
        assertEquals(pos, supergiantTnt.lastPos);

        // 3. Legacy BlockTinyTNT bridge instance (subclass of TinyTNTBlock): also matches and invokes startFuse.
        final RecordingLegacyBlockTinyTnt legacyTnt = new RecordingLegacyBlockTinyTnt();
        assertEquals(Boolean.TRUE, tryIgnite.invoke(null, legacyTnt, null, pos, null));
        assertEquals(1, legacyTnt.fuseCalls);
        assertEquals(pos, legacyTnt.lastPos);

        // 4. Control check: untransformed probe in the SAME blocking loader reproduces the original NoClassDefFoundError!
        final ClassLoader untransformedBlockingLoader = new ClassLoader(LegacyTinyTntCompatTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
                if ("appeng.block.misc.BlockTinyTNT".equals(name)) {
                    throw new ClassNotFoundException("Blocked by test sandbox: " + name);
                }
                if (TARGET_CLASS.equals(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        loaded = defineClass(name, originalProbe, 0, originalProbe.length);
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };
        final Class<?> untransformedClass = Class.forName(TARGET_CLASS, true, untransformedBlockingLoader);
        final Method untransformedIgnite = untransformedClass.getMethod(
            "tryIgnite",
            Block.class,
            World.class,
            BlockPos.class,
            EntityLivingBase.class
        );
        final Throwable thrown = assertThrows(
            java.lang.reflect.InvocationTargetException.class,
            () -> untransformedIgnite.invoke(null, normalBlock, null, pos, null)
        );
        assertTrue(
            thrown.getCause() instanceof NoClassDefFoundError,
            "Untransformed probe without BlockTinyTNT must reproduce NoClassDefFoundError, got: " + thrown.getCause()
        );
    }

    @Test
    void untransformedLegacyCallerWithBridgeOnClasspathAvoidsNoClassDefFoundError() throws Exception {
        final byte[] originalProbe = buildSyntheticFlintAndSteelProbe(TARGET_INTERNAL);
        final ClassLoader bridgeLoader = new ClassLoader(LegacyTinyTntCompatTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
                if (TARGET_CLASS.equals(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        loaded = defineClass(name, originalProbe, 0, originalProbe.length);
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };

        final Class<?> untransformedClass = Class.forName(TARGET_CLASS, true, bridgeLoader);
        final Method tryIgnite = untransformedClass.getMethod(
            "tryIgnite",
            Block.class,
            World.class,
            BlockPos.class,
            EntityLivingBase.class
        );

        final BlockPos pos = new BlockPos(1, 2, 3);
        final Block normalBlock = new Block(Material.ROCK) {
        };
        assertEquals(Boolean.FALSE, tryIgnite.invoke(null, normalBlock, null, pos, null));

        final RecordingLegacyBlockTinyTnt legacyTnt = new RecordingLegacyBlockTinyTnt();
        assertEquals(Boolean.TRUE, tryIgnite.invoke(null, legacyTnt, null, pos, null));
        assertEquals(1, legacyTnt.fuseCalls);
        assertEquals(pos, legacyTnt.lastPos);
    }

    @Test
    void transformerDoesNotRewriteUnrelatedConstructorsOrMethodsOnBlockTinyTnt() {
        final ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, TARGET_INTERNAL, null, "java/lang/Object", null);
        final MethodVisitor mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "constructLegacy",
            "()Ljava/lang/Object;",
            null,
            null
        );
        mv.visitCode();
        mv.visitTypeInsn(Opcodes.NEW, LEGACY_TINY_TNT_INTERNAL);
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, LEGACY_TINY_TNT_INTERNAL, "<init>", "()V", false);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();

        final byte[] bytes = cw.toByteArray();
        final byte[] result = new LegacyTinyTntTransformer(true).transform(TARGET_CLASS, TARGET_CLASS, bytes);
        assertSame(
            bytes,
            result,
            "Transformer must leave NEW/INVOKESPECIAL on BlockTinyTNT untouched"
        );
    }

    private static byte[] buildSyntheticFlintAndSteelProbe(final String internalName) {
        final ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, internalName, null, "java/lang/Object", null);

        final MethodVisitor mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "tryIgnite",
            "(Lnet/minecraft/block/Block;Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/entity/EntityLivingBase;)Z",
            null,
            null
        );
        mv.visitCode();
        final Label notTinyTnt = new Label();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.INSTANCEOF, LEGACY_TINY_TNT_INTERNAL);
        mv.visitJumpInsn(Opcodes.IFEQ, notTinyTnt);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.CHECKCAST, LEGACY_TINY_TNT_INTERNAL);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitVarInsn(Opcodes.ALOAD, 2);
        mv.visitVarInsn(Opcodes.ALOAD, 3);
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            LEGACY_TINY_TNT_INTERNAL,
            START_FUSE_NAME,
            START_FUSE_DESC,
            false
        );
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);

        mv.visitLabel(notTinyTnt);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] loadRealFlintAndSteelBytes() throws Exception {
        assertTrue(Files.isRegularFile(GTLITECORE_JAR), "Missing local gtlitecore jar: " + GTLITECORE_JAR);
        try (JarFile jar = new JarFile(GTLITECORE_JAR.toFile())) {
            final JarEntry entry = jar.getJarEntry(TARGET_INTERNAL + ".class");
            assertNotNull(entry, "Missing FlintAndSteelToolBehavior.class in " + GTLITECORE_JAR);
            try (InputStream in = jar.getInputStream(entry)) {
                return in.readAllBytes();
            }
        }
    }

    private static ClassNode readClassNode(final byte[] bytecode) {
        final ClassNode node = new ClassNode();
        new ClassReader(bytecode).accept(node, 0);
        return node;
    }

    private static MethodNode findMethod(final ClassNode node, final String name) {
        for (final MethodNode method : node.methods) {
            if (name.equals(method.name)) {
                return method;
            }
        }
        return null;
    }

    private static int countTypeInsn(final MethodNode method, final int opcode, final String desc) {
        int count = 0;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == opcode && insn instanceof TypeInsnNode typeInsn && desc.equals(typeInsn.desc)) {
                count++;
            }
        }
        return count;
    }

    private static int countStartFuseInvoke(final MethodNode method, final String owner) {
        int count = 0;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.INVOKEVIRTUAL
                && insn instanceof MethodInsnNode methodInsn
                && owner.equals(methodInsn.owner)
                && START_FUSE_NAME.equals(methodInsn.name)
                && START_FUSE_DESC.equals(methodInsn.desc)) {
                count++;
            }
        }
        return count;
    }

    private static void assertNoSymbolicReferencesTo(final String classResource, final String... forbiddenPrefixes)
        throws Exception {
        final byte[] raw;
        try (InputStream in = LegacyTinyTntCompatTest.class.getClassLoader().getResourceAsStream(classResource)) {
            assertNotNull(in, "Missing class resource: " + classResource);
            raw = in.readAllBytes();
        }
        final List<String> references = new ArrayList<>();
        final ClassReader reader = new ClassReader(raw);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(final int version,
                              final int access,
                              final String name,
                              final String signature,
                              final String superName,
                              final String[] interfaces) {
                if (superName != null) {
                    references.add(superName);
                }
                if (interfaces != null) {
                    for (final String itf : interfaces) {
                        references.add(itf);
                    }
                }
            }

            @Override
            public FieldVisitor visitField(final int access,
                                           final String name,
                                           final String descriptor,
                                           final String signature,
                                           final Object value) {
                if (descriptor != null) {
                    references.add(descriptor);
                }
                return null;
            }

            @Override
            public MethodVisitor visitMethod(final int access,
                                             final String name,
                                             final String descriptor,
                                             final String signature,
                                             final String[] exceptions) {
                if (descriptor != null) {
                    references.add(descriptor);
                }
                if (exceptions != null) {
                    for (final String ex : exceptions) {
                        references.add(ex);
                    }
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitTypeInsn(final int opcode, final String type) {
                        if (type != null) {
                            references.add(type);
                        }
                    }

                    @Override
                    public void visitFieldInsn(final int opcode,
                                               final String owner,
                                               final String fieldName,
                                               final String fieldDesc) {
                        if (owner != null) {
                            references.add(owner);
                        }
                        if (fieldDesc != null) {
                            references.add(fieldDesc);
                        }
                    }

                    @Override
                    public void visitMethodInsn(final int opcode,
                                                final String owner,
                                                final String methodName,
                                                final String methodDesc,
                                                final boolean isInterface) {
                        if (owner != null) {
                            references.add(owner);
                        }
                        if (methodDesc != null) {
                            references.add(methodDesc);
                        }
                    }
                };
            }
        }, 0);

        for (final String ref : references) {
            for (final String forbidden : forbiddenPrefixes) {
                assertFalse(
                    ref.contains(forbidden),
                    classResource + " must not symbolically reference " + forbidden + " (found: " + ref + ")"
                );
            }
        }
    }

    private static final class RecordingTinyTntBlock extends TinyTNTBlock {
        int fuseCalls;
        BlockPos lastPos;

        RecordingTinyTntBlock() {
            super(Material.TNT);
        }

        @Override
        public void startFuse(final World world, final BlockPos pos, final EntityLivingBase igniter) {
            this.fuseCalls++;
            this.lastPos = pos;
        }
    }

    private static final class RecordingLegacyBlockTinyTnt extends BlockTinyTNT {
        int fuseCalls;
        BlockPos lastPos;

        RecordingLegacyBlockTinyTnt() {
            super();
        }

        @Override
        public void startFuse(final World world, final BlockPos pos, final EntityLivingBase igniter) {
            this.fuseCalls++;
            this.lastPos = pos;
        }
    }
}
