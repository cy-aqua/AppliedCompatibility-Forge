package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import gregtech.common.metatileentities.MetaTileEntities;
import net.minecraft.block.Block;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

public final class MEAssemblies {
    public static MetaTileEntityMEInputAssembly INPUT;
    public static MetaTileEntityMEOutputAssembly OUTPUT;

    // All mods have completed preInit. Use the existing GT machine block and registry.
    @SubscribeEvent
    public static void register(RegistryEvent.Register<Block> event) {
        if (MetaTileEntities.ITEM_IMPORT_BUS_ME == null) return;
        INPUT = MetaTileEntities.registerMetaTileEntity(29980,
            new MetaTileEntityMEInputAssembly(new ResourceLocation("gregtech", "ac_me_input_assembly")));
        OUTPUT = MetaTileEntities.registerMetaTileEntity(29981,
            new MetaTileEntityMEOutputAssembly(new ResourceLocation("gregtech", "ac_me_output_assembly")));
    }
}
