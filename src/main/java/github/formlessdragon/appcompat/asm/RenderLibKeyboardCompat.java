package github.formlessdragon.appcompat.asm;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static org.objectweb.asm.Opcodes.*;

/**
 * RenderLibPlugin excludes meldexun.renderlib.asm from LaunchWrapper transformations.
 * Its tweaker only emits the Hook owner as a string. Define the fixed class in the
 * already loaded plugin's package during coremod injection, before any keyboard use.
 * Never resolve the original Hook, even with initialization disabled.
 */
public final class RenderLibKeyboardCompat {
    static final String HOOK = "meldexun/renderlib/asm/AsyncKeyboardTransformer$Hook";
    static final String BACKEND = "org/lwjglx/input/Keyboard";

    private RenderLibKeyboardCompat() {}

    public static void install(boolean client, ClassLoader loader) {
        if (!client || loader == null || loader.getResource(HOOK + ".class") == null) return;
        try {
            Class<?> plugin = Class.forName("meldexun.renderlib.asm.RenderLibPlugin", false, loader);
            ClassLoader owner = plugin.getClassLoader();
            ClassNode backend = read(owner, BACKEND);
            // LaunchWrapper can delegate class loading without delegating resource lookup.
            if (backend == null) {
                try {
                    Class<?> keyboard = Class.forName(BACKEND.replace('/', '.'), false, owner);
                    backend = read(keyboard.getClassLoader(), BACKEND);
                } catch (ClassNotFoundException absent) {
                    return;
                }
            }
            if (backend == null || keyMethod(backend) == null) return;
            ClassNode hook = read(owner, HOOK);
            if (hook == null) return;
            byte[] patched = patch(hook);
            if (patched == null) return;
            MethodHandles.privateLookupIn(plugin, MethodHandles.lookup()).defineClass(patched);
            LogManager.getLogger("AppliedCompatibility").info("Installed RenderLib lwjgl3ify keyboard hook");
        } catch (IOException | ReflectiveOperationException | LinkageError | RuntimeException e) {
            LogManager.getLogger("AppliedCompatibility").warn("Cannot install RenderLib keyboard hook", e);
        }
    }

    private static ClassNode read(ClassLoader loader, String name) throws IOException {
        try (InputStream in = loader.getResourceAsStream(name + ".class")) {
            if (in == null) return null;
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return name.equals(node.name) ? node : null;
        }
    }

    private static MethodNode keyMethod(ClassNode node) {
        for (MethodNode method : node.methods) {
            if ("isKeyDown".equals(method.name) && "(I)Z".equals(method.desc)
                && (method.access & (ACC_PUBLIC | ACC_STATIC)) == (ACC_PUBLIC | ACC_STATIC)) return method;
        }
        return null;
    }

    static byte[] patch(ClassNode hook) {
        MethodNode key = keyMethod(hook);
        if (!HOOK.equals(hook.name) || key == null) return null;
        MethodNode initializer = null;
        for (MethodNode method : hook.methods) {
            if (!"<clinit>".equals(method.name)) continue;
            for (var insn : method.instructions.toArray()) {
                if (insn instanceof LdcInsnNode ldc && "keyDownBuffer".equals(ldc.cst)) initializer = method;
            }
        }
        if (initializer == null) return null;
        hook.methods.remove(initializer);
        hook.methods.remove(key);
        var mv = hook.visitMethod(key.access, key.name, key.desc, null, null);
        mv.visitCode();
        Label invalid = new Label();
        mv.visitVarInsn(ILOAD, 0);
        mv.visitJumpInsn(IFLE, invalid);
        mv.visitVarInsn(ILOAD, 0);
        mv.visitIntInsn(SIPUSH, 256);
        mv.visitJumpInsn(IF_ICMPGE, invalid);
        mv.visitVarInsn(ILOAD, 0);
        // lwjglx maps LWJGL key codes to SDL scancodes and checks the live buffer limit.
        mv.visitMethodInsn(INVOKESTATIC, BACKEND, "isKeyDown", "(I)Z", false);
        mv.visitInsn(IRETURN);
        mv.visitLabel(invalid);
        mv.visitInsn(ICONST_0);
        mv.visitInsn(IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        hook.accept(writer);
        return writer.toByteArray();
    }
}
