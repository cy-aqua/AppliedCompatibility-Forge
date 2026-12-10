package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.AECapabilities;
import appeng.me.helpers.IGridProxyable;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Mod.EventBusSubscriber(modid = "appliedenergistics2")
public final class GtceuHostCapabilities {
    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<TileEntity> event) {
        TileEntity tile = event.getObject();
        if (!tile.getClass().getName().equals("gregtech.api.metatileentity.MetaTileEntityHolder")
            || !(tile instanceof IGridProxyable host)) return;
        var adapter = new GtceuInWorldGridNodeHostAdapter(host);
        event.addCapability(new ResourceLocation("appliedenergistics2", "gtceu_grid_host"), new ICapabilityProvider() {
            public boolean hasCapability(Capability<?> capability, EnumFacing side) {
                return capability == AECapabilities.IN_WORLD_GRID_NODE_HOST;
            }
            public <T> T getCapability(Capability<T> capability, EnumFacing side) {
                return hasCapability(capability, side) ? AECapabilities.IN_WORLD_GRID_NODE_HOST.cast(adapter) : null;
            }
        });
    }
}
