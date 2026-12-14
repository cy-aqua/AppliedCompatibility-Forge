import github.formlessdragon.appcompat.bridge.gtceu.assembly.MEAssemblies
import gregtech.common.metatileentities.MetaTileEntities

if (MEAssemblies.INPUT == null || MEAssemblies.OUTPUT == null) {
    throw new IllegalStateException('ME assemblies missing at postInit')
}

crafting.shapelessBuilder()
    .name(new net.minecraft.util.ResourceLocation('appcompat:me_input_assembly'))
    .input([MetaTileEntities.ITEM_IMPORT_BUS_ME.getStackForm(), MetaTileEntities.FLUID_IMPORT_HATCH_ME.getStackForm()])
    .output(MEAssemblies.INPUT.getStackForm())
    .register()

crafting.shapelessBuilder()
    .name(new net.minecraft.util.ResourceLocation('appcompat:me_output_assembly'))
    .input([MetaTileEntities.ITEM_EXPORT_BUS_ME.getStackForm(), MetaTileEntities.FLUID_EXPORT_HATCH_ME.getStackForm()])
    .output(MEAssemblies.OUTPUT.getStackForm())
    .register()
