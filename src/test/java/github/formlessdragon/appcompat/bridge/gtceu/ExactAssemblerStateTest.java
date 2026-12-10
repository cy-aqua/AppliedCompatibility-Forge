package github.formlessdragon.appcompat.bridge.gtceu;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
public class ExactAssemblerStateTest {
 public static class MetalBlock extends gregtech.api.block.VariantBlock<gregtechlite.gtlitecore.common.block.variant.MetalCasing.Enum01> {
  public MetalBlock(){super(net.minecraft.block.material.Material.IRON);}
 }
 public static void initStates() throws Exception {
  net.minecraft.init.Bootstrap.register();
  Class.forName("gregtech.api.GregTechAPI").getField("moduleManager").set(null,Class.forName("gregtech.modules.ModuleManager").getMethod("getInstance").invoke(null));
  Class.forName("gregtechlite.gtlitecore.common.block.GTLiteBlocks").getField("METAL_CASING_01").set(null,new MetalBlock());
  Class.forName("gregtech.common.blocks.MetaBlocks").getField("BOILER_CASING").set(null,new gregtech.common.blocks.BlockBoilerCasing());
  Class.forName("gregtech.common.blocks.MetaBlocks").getField("TRANSPARENT_CASING").set(null,new gregtech.common.blocks.BlockGlassCasing());
 }
 @Test void actualLargeAssemblerItemChain() throws Exception {initStates();LegacyCraftingBridgeTest.init();try{new RealPatternPushTest().run(false,true);}finally{LegacyCraftingBridgeTest.restoreSide();}}
 @Test void actualLargeAssemblerFluidChain() throws Exception {initStates();LegacyCraftingBridgeTest.init();try{new RealPatternPushTest().run(true,true);}finally{LegacyCraftingBridgeTest.restoreSide();}}
 @Test void initializeActualAssemblerClass() throws Exception {
  initStates();var c=Class.forName("gregtechlite.gtlitecore.common.metatileentity.multiblock.advanced.MultiblockAssembler");
  assertNotNull(RealPatternInventoryTest.unsafe().allocateInstance(c));
  for(String[] entry:new String[][]{{"casingState","5"},{"pipeCasingState","3"},{"glassCasingState","0"}}){var f=c.getDeclaredField(entry[0]);f.setAccessible(true);var state=(net.minecraft.block.state.IBlockState)f.get(null);assertEquals(Integer.parseInt(entry[1]),state.getBlock().getMetaFromState(state));}

 }
}
