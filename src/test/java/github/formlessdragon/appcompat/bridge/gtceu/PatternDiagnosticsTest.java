package github.formlessdragon.appcompat.bridge.gtceu;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.init.*;
class PatternDiagnosticsTest {
 @BeforeAll static void init(){Bootstrap.register();}
 @Test void diagnosticLateQueueRequiresExplicitProperty(){
  String old=System.getProperty("appcompat.patternDiagnostics");try{System.clearProperty("appcompat.patternDiagnostics");var loader=new github.formlessdragon.appcompat.AppCompatLateMixinLoader();assertFalse(loader.shouldMixinConfigQueue("appcompat.pattern-diagnostics.mixin.json"));assertTrue(loader.shouldMixinConfigQueue("appcompat.quantity.mixin.json"));System.setProperty("appcompat.patternDiagnostics","true");assertTrue(loader.shouldMixinConfigQueue("appcompat.pattern-diagnostics.mixin.json"));}finally{if(old==null)System.clearProperty("appcompat.patternDiagnostics");else System.setProperty("appcompat.patternDiagnostics",old);}
 }
 @Test void actualInventoriesAndUpdateFlagAreUnchangedAndLogsAreLimited() throws Exception {
  var hostType=Class.forName("gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch");Object host=RealPatternInventoryTest.unsafe().allocateInstance(hostType);
  var slotType=Class.forName(hostType.getName()+"$PatternSlot");Object slot=RealPatternInventoryTest.unsafe().allocateInstance(slotType);
  var item=new ItemStack(Items.IRON_INGOT,7);var items=new ArrayList<ItemStack>();items.add(item);items.add(ItemStack.EMPTY);
  var fluid=new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER,250);var fluids=new ArrayList<net.minecraftforge.fluids.FluidStack>();fluids.add(fluid);
  RealPatternInventoryTest.set(slot,"itemInventory",items);RealPatternInventoryTest.set(slot,"fluidInventory",fluids);
  Object slots=java.lang.reflect.Array.newInstance(slotType,36);java.lang.reflect.Array.set(slots,0,slot);RealPatternInventoryTest.set(host,"internalInventory",slots);RealPatternInventoryTest.set(host,"justHadNewItems",true);
  Object ctrl=RealPatternInventoryTest.unsafe().allocateInstance(Class.forName("gregtech.common.metatileentities.multi.electric.MetaTileEntityVacuumFreezer"));RealPatternInventoryTest.set(ctrl,"multiblockParts",List.of(host));RealPatternInventoryTest.set(host,"controllerTile",ctrl);
  Object logic=RealPatternInventoryTest.unsafe().allocateInstance(Class.forName("gregtech.api.capability.impl.MultiblockRecipeLogic"));RealPatternInventoryTest.set(logic,"metaTileEntity",ctrl);RealPatternInventoryTest.set(ctrl,"recipeMapWorkable",logic);
  var events=new ArrayList<String>();var appender=new org.apache.logging.log4j.core.appender.AbstractAppender("pattern-diagnostic-test",null,org.apache.logging.log4j.core.layout.PatternLayout.createDefaultLayout(),false){public void append(org.apache.logging.log4j.core.LogEvent event){events.add(event.getMessage().getFormattedMessage());}};appender.start();
  var logger=(org.apache.logging.log4j.core.Logger)github.formlessdragon.appcompat.AppliedCompatibility.LOGGER;var level=logger.getLevel();logger.setLevel(org.apache.logging.log4j.Level.INFO);logger.addAppender(appender);
  String old=System.getProperty("appcompat.patternDiagnostics");try{System.setProperty("appcompat.patternDiagnostics","true");String before=PatternDiagnostics.snapshot(logic);for(int i=0;i<100;i++){PatternDiagnostics.beginSearch(logic);PatternDiagnostics.beginPrepare(logic);PatternDiagnostics.result("power",false);PatternDiagnostics.mapResult(null,null,32,1,1);PatternDiagnostics.push(host,"accepted");PatternDiagnostics.endSearch(logic);}assertEquals(before,PatternDiagnostics.snapshot(logic));assertEquals(true,PatternDiagnostics.field(host,"justHadNewItems"));assertEquals(7,item.getCount());assertEquals(250,fluid.amount);assertEquals(2,items.size(),"Diagnostics must not clean empty inventory entries");assertTrue(events.size()<=5,"No per-tick log flood: "+events.size());assertFalse(events.isEmpty());}finally{PatternDiagnostics.endSearch(logic);if(old==null)System.clearProperty("appcompat.patternDiagnostics");else System.setProperty("appcompat.patternDiagnostics",old);logger.removeAppender(appender);logger.setLevel(level);appender.stop();}
 }
}
