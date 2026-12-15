package github.formlessdragon.appcompat.bridge.ingameime;

import java.lang.reflect.Method;

/**
 * Resolves the Win32 HWND of the current SDL3 window for IngameIME 1.0.2.
 * <p>
 * IngameIME 1.0.2 only knows how to convert the legacy LWJGL/GLFW window pointer into a Win32
 * HWND. Under lwjgl3ify the game window is an SDL3 window ({@code org.lwjglx.opengl.Display}),
 * so the legacy conversion returns 0 and IngameIME never creates its native TSF/IMM32 context.
 * <p>
 * Every optional SDL/LWJGL class is looked up by name and invoked through reflection so this
 * class never links IngameIME, SDL, or lwjgl3ify classes when they are absent (dedicated server,
 * vanilla LWJGL2, or IngameIME not installed). Missing classes, missing native symbols, and
 * reflection failures all degrade to {@code 0L}.
 */
public final class IngameImeHwndBridge {

    public static final String SDL_VIDEO_CLASS = "org.lwjgl.sdl.SDLVideo";
    public static final String SDL_PROPERTIES_CLASS = "org.lwjgl.sdl.SDLProperties";
    /** Value of {@code SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER} in lwjgl-sdl 3.4.3. */
    public static final String SDL_WINDOW_WIN32_HWND_PROPERTY = "SDL.window.win32.hwnd";
    public static final String LWJGL3IFY_DISPLAY_CLASS = "org.lwjglx.opengl.Display";
    public static final String LWJGL3IFY_DISPLAY_WINDOW_METHOD = "getWindow";
    public static final String LWJGL3IFY_DISPLAY_SDL_WINDOW_FIELD = "sdlWindow";
    public static final String SDL_GL_GET_CURRENT_WINDOW_METHOD = "SDL_GL_GetCurrentWindow";
    public static final String SDL_GET_WINDOW_PROPERTIES_METHOD = "SDL_GetWindowProperties";
    public static final String SDL_GET_POINTER_PROPERTY_METHOD = "SDL_GetPointerProperty";

    private IngameImeHwndBridge() {
    }

    /** Supplies a candidate {@code SDL_Window*} pointer (0 when unavailable). */
    @FunctionalInterface
    public interface WindowPointerProvider {
        long getWindowPointer();
    }

    /** Converts an {@code SDL_Window*} pointer into its Win32 HWND (0 when unavailable). */
    @FunctionalInterface
    public interface Win32HwndLookup {
        long getWin32Hwnd(long sdlWindow);
    }

    /** The two exact lwjgl-sdl 3.4.3 calls needed to read a window's Win32 HWND property. */
    public interface SdlWindowProperties {
        int getWindowProperties(long sdlWindow);

        long getPointerProperty(int properties, String name, long defaultValue);
    }

    /**
     * Returns the original HWND when IngameIME already resolved one, otherwise falls back to SDL3.
     */
    public static long resolveWin32Hwnd(final long originalHwnd) {
        if (originalHwnd != 0L) {
            return originalHwnd;
        }
        return resolveSdlWin32Hwnd();
    }

    /**
     * Mixin fallback entry point. Returns the current main window's Win32 HWND, or 0 if SDL3,
     * lwjgl3ify, or the Win32 window property is unavailable.
     */
    public static long resolveSdlWin32Hwnd() {
        return resolveSdlWin32Hwnd(defaultWindowPointerProviders(), IngameImeHwndBridge::lookupWin32Hwnd);
    }

    static long resolveWin32Hwnd(final long originalHwnd, final WindowPointerProvider[] providers,
                                 final Win32HwndLookup lookup) {
        if (originalHwnd != 0L) {
            return originalHwnd;
        }
        return resolveSdlWin32Hwnd(providers, lookup);
    }

    /**
     * Pure strategy used by tests: try every window pointer provider in order and return the
     * first HWND resolved from a non-zero SDL window. Provider/lookup failures are skipped.
     */
    static long resolveSdlWin32Hwnd(final WindowPointerProvider[] providers, final Win32HwndLookup lookup) {
        if (providers == null || lookup == null) {
            return 0L;
        }
        for (final WindowPointerProvider provider : providers) {
            if (provider == null) {
                continue;
            }
            final long sdlWindow;
            try {
                sdlWindow = provider.getWindowPointer();
            } catch (final Throwable ignored) {
                continue;
            }
            if (sdlWindow == 0L) {
                continue;
            }
            final long hwnd;
            try {
                hwnd = lookup.getWin32Hwnd(sdlWindow);
            } catch (final Throwable ignored) {
                continue;
            }
            if (hwnd != 0L) {
                return hwnd;
            }
        }
        return 0L;
    }

    /**
     * Pure property lookup: {@code SDLVideo.SDL_GetWindowProperties(long)} followed by
     * {@code SDLProperties.SDL_GetPointerProperty(int, CharSequence, long)} with
     * {@code "SDL.window.win32.hwnd"}.
     */
    static long lookupWin32Hwnd(final long sdlWindow, final SdlWindowProperties sdl) {
        if (sdlWindow == 0L || sdl == null) {
            return 0L;
        }
        try {
            final int properties = sdl.getWindowProperties(sdlWindow);
            if (properties == 0) {
                return 0L;
            }
            final long hwnd = sdl.getPointerProperty(properties, SDL_WINDOW_WIN32_HWND_PROPERTY, 0L);
            return hwnd == 0L ? 0L : hwnd;
        } catch (final Throwable ignored) {
            return 0L;
        }
    }

    static WindowPointerProvider[] defaultWindowPointerProviders() {
        return new WindowPointerProvider[] {
            IngameImeHwndBridge::lwjgl3ifyDisplayGetWindow,
            IngameImeHwndBridge::lwjgl3ifyDisplaySdlWindowField,
            IngameImeHwndBridge::sdlGlGetCurrentWindow
        };
    }

    private static long lwjgl3ifyDisplayGetWindow() {
        try {
            final Class<?> display = findClass(LWJGL3IFY_DISPLAY_CLASS);
            final Method method = display.getMethod(LWJGL3IFY_DISPLAY_WINDOW_METHOD);
            final Object value = method.invoke(null);
            return value instanceof Long ? ((Long) value).longValue() : 0L;
        } catch (final Throwable ignored) {
            return 0L;
        }
    }

    private static long lwjgl3ifyDisplaySdlWindowField() {
        try {
            final Class<?> display = findClass(LWJGL3IFY_DISPLAY_CLASS);
            final Object value = display.getField(LWJGL3IFY_DISPLAY_SDL_WINDOW_FIELD).get(null);
            return value instanceof Long ? ((Long) value).longValue() : 0L;
        } catch (final Throwable ignored) {
            return 0L;
        }
    }

    private static long sdlGlGetCurrentWindow() {
        try {
            final Class<?> sdlVideo = findClass(SDL_VIDEO_CLASS);
            final Method method = sdlVideo.getMethod(SDL_GL_GET_CURRENT_WINDOW_METHOD);
            final Object value = method.invoke(null);
            return value instanceof Long ? ((Long) value).longValue() : 0L;
        } catch (final Throwable ignored) {
            return 0L;
        }
    }

    private static long lookupWin32Hwnd(final long sdlWindow) {
        return lookupWin32Hwnd(sdlWindow, new ReflectionSdlWindowProperties());
    }

    private static Class<?> findClass(final String className) throws ClassNotFoundException {
        final ClassLoader ownLoader = IngameImeHwndBridge.class.getClassLoader();
        try {
            return Class.forName(className, false, ownLoader);
        } catch (final ClassNotFoundException first) {
            final ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
            if (contextLoader != null && contextLoader != ownLoader) {
                return Class.forName(className, false, contextLoader);
            }
            throw first;
        }
    }

    private static final class ReflectionSdlWindowProperties implements SdlWindowProperties {

        @Override
        public int getWindowProperties(final long sdlWindow) {
            try {
                final Class<?> sdlVideo = findClass(SDL_VIDEO_CLASS);
                final Method method = sdlVideo.getMethod(SDL_GET_WINDOW_PROPERTIES_METHOD, long.class);
                final Object value = method.invoke(null, Long.valueOf(sdlWindow));
                return value instanceof Number ? ((Number) value).intValue() : 0;
            } catch (final Throwable ignored) {
                return 0;
            }
        }

        @Override
        public long getPointerProperty(final int properties, final String name, final long defaultValue) {
            try {
                final Class<?> sdlProperties = findClass(SDL_PROPERTIES_CLASS);
                final Method method = sdlProperties.getMethod(
                    SDL_GET_POINTER_PROPERTY_METHOD,
                    int.class,
                    CharSequence.class,
                    long.class
                );
                final Object value = method.invoke(
                    null,
                    Integer.valueOf(properties),
                    name,
                    Long.valueOf(defaultValue)
                );
                return value instanceof Number ? ((Number) value).longValue() : 0L;
            } catch (final Throwable ignored) {
                return 0L;
            }
        }
    }
}
