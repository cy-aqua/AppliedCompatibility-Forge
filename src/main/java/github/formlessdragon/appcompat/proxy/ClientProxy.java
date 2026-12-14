package github.formlessdragon.appcompat.proxy;

import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class ClientProxy extends CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        if (Loader.isModLoaded("gregtech")) {
            github.formlessdragon.appcompat.bridge.gtceu.assembly.AssemblyTextures.init();
        }
    }

    public void init(FMLInitializationEvent event) {
        super.init(event);
        github.formlessdragon.appcompat.client.PatternMasterHighlightHandler.register();
    }

    public void postInit(FMLPostInitializationEvent event) {
        super.postInit(event);
    }

    @Override
    public void receiveLegacyFluidSlots(github.formlessdragon.appcompat.bridge.ae.LegacyFluidSlotsMessage message) {
        github.formlessdragon.appcompat.client.LegacyFluidSlotsHandler.handle(message);
    }

}
