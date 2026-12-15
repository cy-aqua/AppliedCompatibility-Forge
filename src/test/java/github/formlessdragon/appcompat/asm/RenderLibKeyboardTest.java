package github.formlessdragon.appcompat.asm;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import static github.formlessdragon.appcompat.asm.RenderLibKeyboardCompat.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

class RenderLibKeyboardTest {
    private static final String PLUGIN = "meldexun/renderlib/asm/RenderLibPlugin";
    private static final Path MODS = Path.of("../gtlite-minimal-test/stage5/full/mods");
    private static final Path RENDER = MODS.resolve("RenderLib-1.12.2-1.4.5.jar");

    @TempDir Path root;

    private static ClassWriter fixture(String name) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, name, null, "java/lang/Object", null);
        return writer;
    }

    private void write(String name, byte[] bytes) throws Exception {
        Path file = root.resolve(name + ".class");
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }

    private byte[] hookBytes() throws Exception {
        if (Files.exists(RENDER)) {
            try (var jar = new java.util.jar.JarFile(RENDER.toFile())) {
                return jar.getInputStream(jar.getJarEntry(HOOK + ".class")).readAllBytes();
            }
        }
        ClassWriter writer = fixture(HOOK);
        var init = writer.visitMethod(ACC_STATIC, "<clinit>", "()V", null, null);
        init.visitLdcInsn("keyDownBuffer");
        init.visitInsn(POP);
        init.visitInsn(ACONST_NULL);
        init.visitInsn(ATHROW);
        init.visitMaxs(0, 0);
        var key = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "isKeyDown", "(I)Z", null, null);
        key.visitInsn(ICONST_0);
        key.visitInsn(IRETURN);
        key.visitMaxs(0, 0);
        return writer.toByteArray();
    }

    private static class Sandbox extends URLClassLoader {
        Sandbox(Path path) throws Exception {
            super(new URL[]{path.toUri().toURL()}, null);
        }

        Class<?> hook() {
            return findLoadedClass(HOOK.replace('/', '.'));
        }
    }

    @Test void missingModsAndServerNeverDefineHook() throws Exception {
        try (var loader = new Sandbox(root)) {
            RenderLibKeyboardCompat.install(true, loader);
            assertNull(loader.hook());
            write(PLUGIN, fixture(PLUGIN).toByteArray());
            write(HOOK, hookBytes());
            RenderLibKeyboardCompat.install(true, loader);
            assertNull(loader.hook());
            backend();
            RenderLibKeyboardCompat.install(false, loader);
            assertNull(loader.hook());
        }
    }

    private void backend() throws Exception {
        ClassWriter writer = fixture(BACKEND);
        writer.visitField(ACC_PUBLIC | ACC_STATIC, "last", "I", null, null);
        var key = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "isKeyDown", "(I)Z", null, null);
        key.visitVarInsn(ILOAD, 0);
        key.visitFieldInsn(PUTSTATIC, BACKEND, "last", "I");
        key.visitVarInsn(ILOAD, 0);
        key.visitInsn(ICONST_1);
        key.visitInsn(IAND);
        key.visitInsn(IRETURN);
        key.visitMaxs(0, 0);
        write(BACKEND, writer.toByteArray());
    }

    @Test void definesInExcludedPackageBeforeFirstUseAndBoundsKeys() throws Exception {
        write(PLUGIN, fixture(PLUGIN).toByteArray());
        write(HOOK, hookBytes());
        backend();
        try (var loader = new Sandbox(root)) {
            RenderLibKeyboardCompat.install(true, loader);
            Class<?> hook = loader.hook();
            assertNotNull(hook);
            assertSame(hook, Class.forName(HOOK.replace('/', '.'), true, loader));
            var method = hook.getMethod("isKeyDown", int.class);
            for (int key : new int[]{1, 42, 255}) assertEquals(key % 2 == 1, method.invoke(null, key));
            for (int key : new int[]{Integer.MIN_VALUE, -1, 0, 256, Integer.MAX_VALUE})
                assertEquals(false, method.invoke(null, key));
            assertEquals(255, loader.loadClass(BACKEND.replace('/', '.')).getField("last").getInt(null));
        }
    }

    @Test void delegatedBackendWithoutLocalResource() throws Exception {
        write(PLUGIN, fixture(PLUGIN).toByteArray());
        write(HOOK, hookBytes());
        backend();
        try (var parent = new Sandbox(root); var loader = new Sandbox(root) {
            @Override public URL getResource(String name) {
                return name.equals(BACKEND + ".class") ? null : super.getResource(name);
            }

            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals(BACKEND.replace('/', '.'))) return parent.loadClass(name);
                return super.loadClass(name, resolve);
            }
        }) {
            RenderLibKeyboardCompat.install(true, loader);
            assertNotNull(loader.hook());
            assertEquals(true, loader.hook().getMethod("isKeyDown", int.class).invoke(null, 1));
        }
    }

    @Test void removesReflectionAndOnlyCallsLwjglxOnce() throws Exception {
        ClassNode original = new ClassNode();
        new ClassReader(hookBytes()).accept(original, 0);
        ClassNode fixed = new ClassNode();
        new ClassReader(patch(original)).accept(fixed, 0);
        assertNull(patch(fixed));
        int calls = 0;
        for (var method : fixed.methods) {
            assertNotEquals("<clinit>", method.name);
            if (!method.name.equals("isKeyDown")) continue;
            for (var insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode call) {
                    assertEquals(INVOKESTATIC, call.getOpcode());
                    assertEquals(BACKEND, call.owner);
                    assertEquals("isKeyDown", call.name);
                    assertEquals("(I)Z", call.desc);
                    calls++;
                }
            }
        }
        assertEquals(1, calls);
    }

    @Test void coremodInstallsDuringInjection() throws Exception {
        ClassNode plugin = new ClassNode();
        new ClassReader("github.formlessdragon.appcompat.AppCompatLoadingPlugin").accept(plugin, 0);
        for (var method : plugin.methods) {
            if (!method.name.equals("injectData")) continue;
            for (var insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode call && call.name.equals("install")
                    && call.owner.equals(RenderLibKeyboardCompat.class.getName().replace('.', '/'))) return;
            }
        }
        fail("Missing keyboard hook bootstrap");
    }
}
