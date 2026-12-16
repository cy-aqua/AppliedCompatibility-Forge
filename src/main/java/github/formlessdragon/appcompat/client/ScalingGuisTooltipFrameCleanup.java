package github.formlessdragon.appcompat.client;

import github.formlessdragon.appcompat.AppliedCompatibility;
import github.formlessdragon.appcompat.bridge.scalingguis.ScalingGuisTooltipMatrixGuard;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;

/**
 * Resets any unmatched ScalingGUIs tooltip matrix-push state at render-frame boundaries and client
 * session teardown so an exception between {@code RenderTooltipEvent.Pre} and {@code PostText} can
 * never leak stale push depth into a subsequent frame.
 */
@Mod.EventBusSubscriber(modid = AppliedCompatibility.LEGACY_AE_MOD_ID, value = Side.CLIENT)
public final class ScalingGuisTooltipFrameCleanup {

    private ScalingGuisTooltipFrameCleanup() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderTickStart(final TickEvent.RenderTickEvent event) {
        if (event == null || event.phase == TickEvent.Phase.START) {
            ScalingGuisTooltipMatrixGuard.reset();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderTickEnd(final TickEvent.RenderTickEvent event) {
        if (event == null || event.phase == TickEvent.Phase.END) {
            ScalingGuisTooltipMatrixGuard.reset();
        }
    }

    @SubscribeEvent
    public static void onDisconnect(final FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        ScalingGuisTooltipMatrixGuard.reset();
    }

    @SubscribeEvent
    public static void onWorldUnload(final WorldEvent.Unload event) {
        if (event != null && event.getWorld() != null && event.getWorld().isRemote) {
            ScalingGuisTooltipMatrixGuard.reset();
        }
    }
}
