package github.formlessdragon.appcompat.asm;

import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyGate;
import github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyPatcher;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Re-entrant classloader bootstrap regression tests for item:156
 * ({@link AppCompatLoadingPlugin} and {@link ServerSideSafetyTransformer}).
 * <p>
 * Reproduces the Forge {@code LaunchClassLoader} path where {@link ServerSideSafetyTransformer} is
 * registered and invoked while loading {@link RenderLibKeyboardCompat} or external classes, which
 * previously caused {@link ClassCircularityError} on {@link ServerSideSafetyPatcher}.
 */
class ServerSideSafetyTransformerBootstrapTest {

    private static final String APPCOMPAT_PREFIX = "github.formlessdragon.appcompat.";
    private static final String PATCHER_CLASS = ServerSideSafetyPatcher.class.getName();
    private static final String GATE_CLASS = ServerSideSafetyGate.class.getName();
    private static final String RENDERLIB_COMPAT_CLASS = RenderLibKeyboardCompat.class.getName();
    private static final String YMA_BOOTSTRAP_CLASS = YmAdditionsBootstrapCompat.class.getName();
    private static final String SERVER_SAFETY_TRANSFORMER_CLASS = ServerSideSafetyTransformer.class.getName();

    @Test
    void loadingPluginDeclaresTargetedTransformerExclusionsPreservingSideTransformer() {
        final IFMLLoadingPlugin.TransformerExclusions annotation =
            AppCompatLoadingPlugin.class.getAnnotation(IFMLLoadingPlugin.TransformerExclusions.class);
        assertNotNull(annotation, "AppCompatLoadingPlugin must declare @IFMLLoadingPlugin.TransformerExclusions");

        final String[] exclusions = annotation.value();
        assertNotNull(exclusions);
        assertTrue(exclusions.length >= 3, "Expected asm package plus serverguard patcher/gate exclusions");

        assertTrue(isExcluded(RENDERLIB_COMPAT_CLASS, exclusions),
            "RenderLibKeyboardCompat must be excluded from LaunchClassLoader transformers");
        assertTrue(isExcluded(YMA_BOOTSTRAP_CLASS, exclusions),
            "YmAdditionsBootstrapCompat must be excluded from LaunchClassLoader transformers");
        assertTrue(isExcluded(SERVER_SAFETY_TRANSFORMER_CLASS, exclusions),
            "ServerSideSafetyTransformer must be excluded from LaunchClassLoader transformers");
        assertTrue(isExcluded(PATCHER_CLASS, exclusions),
            "ServerSideSafetyPatcher must be excluded from LaunchClassLoader transformers");
        assertTrue(isExcluded(GATE_CLASS, exclusions),
            "ServerSideSafetyGate must be excluded from LaunchClassLoader transformers");

        // Mod/bridge/client classes carrying @SideOnly(Side.CLIENT) must NOT be excluded so
        // Forge's SideTransformer continues stripping client-only members on dedicated servers.
        assertFalse(isExcluded("github.formlessdragon.appcompat.bridge.gtceu.assembly.MEAssembly", exclusions),
            "MEAssembly must remain eligible for Forge SideTransformer");
        assertFalse(isExcluded("github.formlessdragon.appcompat.bridge.gtceu.assembly.InputButtons", exclusions),
            "InputButtons must remain eligible for Forge SideTransformer");
        assertFalse(isExcluded("github.formlessdragon.appcompat.proxy.ClientProxy", exclusions),
            "ClientProxy must remain eligible for Forge SideTransformer");
    }

    @Test
    void serverSideSafetyTransformerSkipsSelfPackageAndNullBeforeTouchingPatcher() {
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();
        final byte[] sample = new byte[] { 1, 2, 3, 4 };

        assertSame(sample, transformer.transform(null, null, sample));
        assertSame(sample, transformer.transform(RENDERLIB_COMPAT_CLASS, RENDERLIB_COMPAT_CLASS, sample));
        assertSame(sample, transformer.transform(PATCHER_CLASS, PATCHER_CLASS, sample));
        assertSame(sample, transformer.transform(GATE_CLASS, GATE_CLASS, sample));
        assertSame(sample, transformer.transform(
            "github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyRuntime",
            "github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyRuntime",
            sample
        ));
    }

    @Test
    void reentrantClassLoaderWithoutExclusionsLoadsAppCompatCoremodWithoutCircularity() throws Exception {
        final ReEntrantTransformingClassLoader loader =
            new ReEntrantTransformingClassLoader(getClass().getClassLoader(), new String[0]);

        final String[] transformerNames = new AppCompatLoadingPlugin().getASMTransformerClass();
        assertNotNull(transformerNames);
        assertEquals(4, transformerNames.length);
        for (int i = 0; i < transformerNames.length; i++) {
            loader.registerTransformer(transformerNames[i]);
        }

        // Exact crash sequence from AppCompatLoadingPlugin.injectData(map) line 62:
        // loading RenderLibKeyboardCompat right after registering all 4 ASM transformers.
        final Class<?> renderLibCompat = loader.loadClass(RENDERLIB_COMPAT_CLASS);
        assertSame(loader, renderLibCompat.getClassLoader());
        final Class<?> ymaBootstrap = loader.loadClass(YMA_BOOTSTRAP_CLASS);
        assertSame(loader, ymaBootstrap.getClassLoader());

        // Trigger first-time resolution of ServerSideSafetyPatcher via a non-appcompat class
        // transform: even with zero LaunchClassLoader exclusions, the self-package guard in
        // ServerSideSafetyTransformer must prevent ClassCircularityError on ServerSideSafetyPatcher.
        final byte[] nonTargetBytes = createMinimalClassBytes("com/example/SyntheticBootstrapClass");
        final byte[] nonTargetResult = loader.runTransformers(
            "com.example.SyntheticBootstrapClass",
            "com.example.SyntheticBootstrapClass",
            nonTargetBytes
        );
        assertSame(nonTargetBytes, nonTargetResult);

        // Trigger first-time resolution of ServerSideSafetyGate from inside
        // ServerSideSafetyPatcher.patchBetterQuestingCommandDebug on a synthetic BQ_CommandDebug.
        final byte[] bqDebugBytes = createMinimalBqCommandDebugBytes();
        final byte[] bqDebugResult = loader.runTransformers(
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG,
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG,
            bqDebugBytes
        );
        assertNotNull(bqDebugResult);

        // Verify ServerSideSafetyPatcher and ServerSideSafetyGate were indeed loaded by the
        // isolated re-entrant loader (not delegated to the parent test classloader).
        assertSame(loader, loader.loadClass(PATCHER_CLASS).getClassLoader());
        assertSame(loader, loader.loadClass(GATE_CLASS).getClassLoader());
    }

    @Test
    void reentrantClassLoaderHonoringPluginExclusionsBypassesTransformersForCoremodClasses() throws Exception {
        final IFMLLoadingPlugin.TransformerExclusions annotation =
            AppCompatLoadingPlugin.class.getAnnotation(IFMLLoadingPlugin.TransformerExclusions.class);
        assertNotNull(annotation);

        final ReEntrantTransformingClassLoader loader =
            new ReEntrantTransformingClassLoader(getClass().getClassLoader(), annotation.value());

        final String[] transformerNames = new AppCompatLoadingPlugin().getASMTransformerClass();
        assertNotNull(transformerNames);
        for (int i = 0; i < transformerNames.length; i++) {
            loader.registerTransformer(transformerNames[i]);
        }

        loader.loadClass(RENDERLIB_COMPAT_CLASS);
        loader.loadClass(PATCHER_CLASS);
        loader.loadClass(GATE_CLASS);

        assertFalse(loader.wasTransformed(RENDERLIB_COMPAT_CLASS),
            "RenderLibKeyboardCompat should bypass transformers via @TransformerExclusions");
        assertFalse(loader.wasTransformed(PATCHER_CLASS),
            "ServerSideSafetyPatcher should bypass transformers via @TransformerExclusions");
        assertFalse(loader.wasTransformed(GATE_CLASS),
            "ServerSideSafetyGate should bypass transformers via @TransformerExclusions");
    }

    @Test
    void harnessReproducesClassCircularityErrorForUnguardedReentrantTransformer() throws Exception {
        final ReEntrantTransformingClassLoader loader =
            new ReEntrantTransformingClassLoader(getClass().getClassLoader(), new String[0]);
        loader.registerTransformer(UnguardedCircularTransformer.class.getName());

        final ClassCircularityError error = assertThrows(
            ClassCircularityError.class,
            () -> loader.loadClass(RENDERLIB_COMPAT_CLASS),
            "An unguarded transformer referencing an unloaded helper in the same loader must throw ClassCircularityError"
        );
        assertTrue(
            error.getMessage() != null && error.getMessage().contains("UnguardedCircularHelper"),
            "Expected ClassCircularityError naming UnguardedCircularHelper, got: " + error.getMessage()
        );
    }

    private static boolean isExcluded(final String className, final String[] exclusions) {
        for (int i = 0; i < exclusions.length; i++) {
            if (className.startsWith(exclusions[i])) {
                return true;
            }
        }
        return false;
    }

    private static byte[] createMinimalClassBytes(final String internalName) {
        final ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] createMinimalBqCommandDebugBytes() {
        final ClassWriter cw = new ClassWriter(0);
        cw.visit(
            Opcodes.V1_8,
            Opcodes.ACC_PUBLIC,
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG.replace('.', '/'),
            null,
            "java/lang/Object",
            null
        );
        final MethodVisitor mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC,
            "execute",
            "(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/command/ICommandSender;[Ljava/lang/String;)V",
            null,
            null
        );
        mv.visitCode();
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 4);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Deliberately unguarded transformer mirroring the pre-item:156 bug so the test harness itself
     * is proven to trigger {@link ClassCircularityError}.
     */
    public static final class UnguardedCircularTransformer implements IClassTransformer {
        @Override
        public byte[] transform(final String name, final String transformedName, final byte[] basicClass) {
            if (UnguardedCircularHelper.isTarget(transformedName)) {
                return basicClass;
            }
            return basicClass;
        }
    }

    public static final class UnguardedCircularHelper {
        public static boolean isTarget(final String name) {
            return false;
        }
    }

    /**
     * Minimal child-first re-entrant {@link ClassLoader} that mimics Forge's
     * {@code LaunchClassLoader} behavior for {@code github.formlessdragon.appcompat.*} classes:
     * it reads raw bytecode, runs registered {@link IClassTransformer}s unless the class matches
     * an exclusion prefix, and defines the resulting class.
     */
    private static final class ReEntrantTransformingClassLoader extends ClassLoader {

        private final String[] transformerExclusions;
        private final List<IClassTransformer> transformers = new ArrayList<>();
        private final Set<String> transformedNames = new HashSet<>();

        ReEntrantTransformingClassLoader(final ClassLoader parent, final String[] transformerExclusions) {
            super(parent);
            this.transformerExclusions = transformerExclusions != null ? transformerExclusions.clone() : new String[0];
        }

        void registerTransformer(final String className) throws Exception {
            final Class<?> clazz = loadClass(className);
            final Constructor<?> ctor = clazz.getDeclaredConstructor();
            ctor.setAccessible(true);
            final Object instance = ctor.newInstance();
            if (!(instance instanceof IClassTransformer transformer)) {
                throw new IllegalArgumentException("Not an IClassTransformer: " + className);
            }
            transformers.add(transformer);
        }

        boolean wasTransformed(final String className) {
            return transformedNames.contains(className);
        }

        byte[] runTransformers(final String name, final String transformedName, final byte[] initialBytes) {
            byte[] current = initialBytes;
            for (int i = 0; i < transformers.size(); i++) {
                current = transformers.get(i).transform(name, transformedName, current);
            }
            return current;
        }

        @Override
        protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith(APPCOMPAT_PREFIX)) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    loaded = findClass(name);
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }

        @Override
        protected Class<?> findClass(final String name) throws ClassNotFoundException {
            final String resource = name.replace('.', '/') + ".class";
            byte[] bytes = readClassBytes(resource);
            if (bytes == null) {
                throw new ClassNotFoundException(name);
            }
            if (!isExcluded(name, transformerExclusions)) {
                transformedNames.add(name);
                bytes = runTransformers(name, name, bytes);
            }
            return defineClass(name, bytes, 0, bytes.length);
        }

        private byte[] readClassBytes(final String resource) {
            try (InputStream in = getParent().getResourceAsStream(resource)) {
                if (in == null) {
                    return null;
                }
                final ByteArrayOutputStream out = new ByteArrayOutputStream();
                final byte[] buf = new byte[4096];
                int read;
                while ((read = in.read(buf)) >= 0) {
                    out.write(buf, 0, read);
                }
                return out.toByteArray();
            } catch (final IOException e) {
                return null;
            }
        }
    }
}
