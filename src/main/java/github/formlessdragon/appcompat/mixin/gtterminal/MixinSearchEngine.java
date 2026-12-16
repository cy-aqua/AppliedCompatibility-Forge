package github.formlessdragon.appcompat.mixin.gtterminal;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces the removed Java 21 {@link Thread#stop()} call in GregTech Terminal's
 * {@code SearchEngine.dispose()} with {@link Thread#interrupt()} so searching in the GT Terminal
 * does not throw {@link UnsupportedOperationException}.
 */
@Pseudo
@Mixin(targets = "gregtech.common.gui.widget.terminal.util.SearchEngine", remap = false)
public abstract class MixinSearchEngine {

    @Redirect(
        method = "dispose()V",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/Thread;stop()V"
        ),
        require = 1,
        remap = false
    )
    private void appcompat$redirectThreadStopToInterrupt(final Thread thread) {
        if (thread != null) {
            thread.interrupt();
        }
    }
}
