package github.formlessdragon.appcompat.mixin.ingameime;

import github.formlessdragon.appcompat.bridge.ingameime.IngameImeHwndBridge;
import github.formlessdragon.appcompat.bridge.ingameime.ImeThreadBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bridges IngameIME 1.0.2's Win32 HWND lookup to SDL3 when the original GLFW/LWJGL2 paths fail.
 * <p>
 * The target is referenced by name only; this class must load on the client even if the target
 * class or SDL3 is absent from the classpath. The original {@code getWindowHandle()} result is
 * preserved whenever it is non-zero.
 */
@Mixin(targets = "com.dhj.ingameime.Internal", remap = false)
public abstract class MixinIngameImeInternal {

    // ClientProxy calls this at END of every client tick on all platforms, before
    // pollLinuxEvents itself checks the OS. Never block the SDL thread on the MC task lock.
    @Inject(method = "pollLinuxEvents", at = @At("HEAD"), require = 1, remap = false)
    private static void appcompat$drainCallbacks(final CallbackInfo ci) {
        ImeThreadBridge.drainCallbacks();
    }

    @Inject(method = "destroyInputCtx", at = @At("RETURN"), require = 1, remap = false)
    private static void appcompat$clearCallbacks(final CallbackInfo ci) {
        ImeThreadBridge.clearCallbacks();
    }

    @Inject(method = "getWindowHandle", at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private static void appcompat$resolveSdlWin32Hwnd(final CallbackInfoReturnable<Long> cir) {
        if (cir.getReturnValueJ() != 0L) {
            return;
        }
        final long sdlHwnd = IngameImeHwndBridge.resolveSdlWin32Hwnd();
        if (sdlHwnd != 0L) {
            cir.setReturnValue(Long.valueOf(sdlHwnd));
        }
    }
}
