package github.formlessdragon.appcompat.mixin.ae2additions;

import github.formlessdragon.appcompat.bridge.ingameime.IngameImeHwndBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-only SDL3 Win32 HWND fallback for {@code ae2additions}'s {@code WindowsShellNotifier}.
 * <p>
 * {@code WindowsShellNotifier.resolveNativeWindowHandle()} only attempts GLFW's
 * {@code org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(long)}, returning {@code 0L} under
 * GameFixerUpper/SDL3 where GLFW is absent. When the original lookup returns {@code 0L}, this
 * mixin falls back to {@link IngameImeHwndBridge#resolveSdlWin32Hwnd()} (via
 * {@code SDLVideo.SDL_GetWindowProperties} + {@code SDLProperties.SDL_GetPointerProperty}) without
 * linking any AE2Additions, SDL, LWJGL, or JNA classes.
 */
@Pseudo
@Mixin(targets = "com.formlesslab.ae2additions.client.notification.WindowsShellNotifier", remap = false)
public abstract class MixinWindowsShellNotifier {

    @Inject(
        method = "resolveNativeWindowHandle()J",
        at = @At("RETURN"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$resolveSdlWin32Hwnd(final CallbackInfoReturnable<Long> cir) {
        if (cir.getReturnValueJ() != 0L) {
            return;
        }
        final long hwnd = IngameImeHwndBridge.resolveSdlWin32Hwnd();
        if (hwnd != 0L) {
            cir.setReturnValue(Long.valueOf(hwnd));
        }
    }
}
