package github.formlessdragon.appcompat.mixin.scalingguis;

import github.formlessdragon.appcompat.bridge.scalingguis.ScalingGuisTooltipMatrixGuard;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pairs ScalingGUIs {@code ClientEventHandler.onPreRenderTooltip} matrix pushes with
 * {@code onPostRenderTooltip} pops on the client.
 * <p>
 * The target is referenced by name only with {@code @Pseudo} and {@code remap = false}, so this
 * class never hard-links to {@code spazley.scalingguis.*} when ScalingGUIs is absent.
 */
@Pseudo
@Mixin(targets = "spazley.scalingguis.handlers.ClientEventHandler", remap = false)
public abstract class MixinScalingGuisClientEventHandler {

    @Inject(
        method = "onPreRenderTooltip(Lnet/minecraftforge/client/event/RenderTooltipEvent$Pre;)V",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$recordTooltipMatrixPush(final RenderTooltipEvent.Pre event, final CallbackInfo ci) {
        ScalingGuisTooltipMatrixGuard.recordPush();
    }

    @Inject(
        method = "onPostRenderTooltip(Lnet/minecraftforge/client/event/RenderTooltipEvent$PostText;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$guardTooltipMatrixPop(final RenderTooltipEvent.PostText event, final CallbackInfo ci) {
        if (!ScalingGuisTooltipMatrixGuard.consumePush()) {
            ci.cancel();
        }
    }

    @Inject(
        method = "onClientTick(Lnet/minecraftforge/fml/common/gameevent/TickEvent$ClientTickEvent;)V",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$resetTooltipMatrixOnClientTick(final TickEvent.ClientTickEvent event,
                                                          final CallbackInfo ci) {
        ScalingGuisTooltipMatrixGuard.reset();
    }
}
