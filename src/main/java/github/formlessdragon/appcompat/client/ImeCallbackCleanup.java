package github.formlessdragon.appcompat.client;

import github.formlessdragon.appcompat.AppliedCompatibility;
import github.formlessdragon.appcompat.bridge.ingameime.ImeThreadBridge;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid = AppliedCompatibility.LEGACY_AE_MOD_ID, value = Side.CLIENT)
public final class ImeCallbackCleanup {
    private ImeCallbackCleanup() {
    }

    @SubscribeEvent
    public static void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        ImeThreadBridge.clearCallbacks();
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) {
            ImeThreadBridge.clearCallbacks();
        }
    }
}
