package github.formlessdragon.appcompat.bridge.ingameime;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Links the optional IngameIME call sites once. No optional types appear in our signatures. */
public final class ImeThreadBridge {
    private static final String EXECUTOR = "me.eigenraven.lwjgl3ify.client.MainThreadExec";
    private static final ConcurrentLinkedQueue<Runnable> CALLBACKS = new ConcurrentLinkedQueue<>();

    private ImeThreadBridge() {
    }

    public static CallSite bootstrap(final MethodHandles.Lookup caller, final String name,
                                     final MethodType type) throws ReflectiveOperationException {
        final MethodHandle original = caller.findStatic(caller.lookupClass(), name, type);
        final Window window = System.getProperty("os.name", "").startsWith("Windows")
            ? discover(caller.lookupClass().getClassLoader()) : null;
        if (window == null) {
            return new ConstantCallSite(original);
        }
        return new ConstantCallSite(link(original, name.startsWith("rust_ime_library_") ? window : null));
    }

    static Window discover(final ClassLoader loader) {
        try {
            Class.forName(IngameImeHwndBridge.SDL_VIDEO_CLASS, false, loader);
            return new Window(Class.forName(EXECUTOR, false, loader));
        } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            return null;
        }
    }

    // Only the window path waits. A callback can arrive inside the very JNI call
    // the client is waiting for, so it must never wait for a Minecraft task.
    static MethodHandle link(final MethodHandle target, final Window window) throws ReflectiveOperationException {
        final MethodType type = target.type();
        final MethodHandle dispatch = MethodHandles.lookup().findStatic(ImeThreadBridge.class, "dispatch",
            MethodType.methodType(Object.class, MethodHandle.class, Window.class, Object[].class));
        return MethodHandles.insertArguments(dispatch, 0, target, window)
            .asCollector(Object[].class, type.parameterCount()).asType(type);
    }

    private static Object dispatch(final MethodHandle target, final Window window,
                                   final Object[] args) throws Throwable {
        if (window != null) {
            if ((boolean) window.isMain.invokeExact()) {
                return target.invokeWithArguments(args);
            }
            final Callable<Object> task = () -> invoke(target, args);
            return window.run.invokeExact(task);
        }
        // Rust can reuse the candidate array as soon as this callback returns.
        if (args.length > 0 && args[0] instanceof String[] candidates) {
            args[0] = candidates.clone();
        }
        CALLBACKS.add(() -> invoke(target, args));
        return null;
    }

    public static void drainCallbacks() {
        Runnable task;
        while ((task = CALLBACKS.poll()) != null) {
            try {
                task.run();
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable failure) {
                org.apache.logging.log4j.LogManager.getLogger(ImeThreadBridge.class)
                    .warn("IngameIME callback failed", failure);
            }
        }
    }

    public static void clearCallbacks() {
        CALLBACKS.clear();
    }

    private static Object invoke(final MethodHandle target, final Object[] args) {
        try {
            return target.invokeWithArguments(args);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException(failure);
        }
    }

    static final class Window {
        private final MethodHandle isMain;
        private final MethodHandle run;

        Window(final Class<?> executor) throws ReflectiveOperationException {
            final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            isMain = lookup.findStatic(executor, "isMainThread", MethodType.methodType(boolean.class));
            run = lookup.findStatic(executor, "runOnMainThread", MethodType.methodType(Object.class, Callable.class));
        }
    }
}
