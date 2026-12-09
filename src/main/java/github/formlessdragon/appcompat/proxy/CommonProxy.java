package github.formlessdragon.appcompat.proxy;

import github.formlessdragon.appcompat.AppCompatConfig;
import github.formlessdragon.appcompat.bridge.ae.AppCompatAEHooks;
import github.formlessdragon.appcompat.bridge.ae.LegacyAeItemMappings;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        if (AppCompatConfig.enableLegacyAeItemIdRemapping) {
            LegacyAeItemMappings.init();
        }
    }

    public void init(FMLInitializationEvent event) {
        AppCompatAEHooks.init();
    }

    public void postInit(FMLPostInitializationEvent event) {
    }

    public void receiveLegacyFluidSlots(github.formlessdragon.appcompat.bridge.ae.LegacyFluidSlotsMessage message) {
        // Client-only: handled by the client proxy.
    }

}