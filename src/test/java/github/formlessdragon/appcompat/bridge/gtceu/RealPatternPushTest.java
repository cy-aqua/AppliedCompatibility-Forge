package github.formlessdragon.appcompat.bridge.gtceu;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import ae2.api.stacks.*;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
class RealPatternPushTest {
 static Object machineConfig;static boolean previousMaintenance;
 @BeforeAll static void init() throws Exception {LegacyCraftingBridgeTest.init();machineConfig=Class.forName("gregtech.common.ConfigHolder").getField("machines").get(null);previousMaintenance=machineConfig.getClass().getField("enableMaintenance").getBoolean(machineConfig); }
 @AfterAll static void end() throws Exception {LegacyCraftingBridgeTest.restoreSide();machineConfig.getClass().getField("enableMaintenance").setBoolean(machineConfig,previousMaintenance);}
 public static class ActiveProxy extends appeng.me.helpers.AENetworkProxy {
  public ActiveProxy(){super(null,"fixture",ItemStack.EMPTY,false);}
  @Override public boolean isActive(){return true;}
  @Override public boolean isReady(){return true;}
 }
 static void set(Object o,String n,Object v) throws Exception {RealPatternInventoryTest.set(o,n,v);}
 @Test void actualItemChain() throws Exception {run(false);}
 @Test void actualFluidChain() throws Exception {run(true);}
 void run(boolean fluid) throws Exception {run(fluid,false);}
 void run(boolean fluid,boolean large) throws Exception {
  var hostType=Class.forName("gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch");
  Object host=RealPatternInventoryTest.unsafe().allocateInstance(hostType);
  set(host,"aeProxy",RealPatternInventoryTest.unsafe().allocateInstance(ActiveProxy.class));set(host,"workingEnabled",true);set(host,"mirrors",new ArrayList<>());set(host,"_supportFluids",true);
  var details=LegacyPatternDetails.decode(LegacyCraftingBridgeTest.pattern(fluid),null);
  var slotType=Class.forName(hostType.getName()+"$PatternSlot");Object slot=RealPatternInventoryTest.unsafe().allocateInstance(slotType);
  set(slot,"this$0",host);set(slot,"itemInventory",new ArrayList<ItemStack>());set(slot,"fluidInventory",new ArrayList<net.minecraftforge.fluids.FluidStack>());
  var lazy=Class.forName("kotlin.Lazy");set(slot,"patternDetails$delegate",java.lang.reflect.Proxy.newProxyInstance(lazy.getClassLoader(),new Class<?>[]{lazy},(p,m,a)->m.getName().equals("getValue")?details:true));
  Object slots=java.lang.reflect.Array.newInstance(slotType,36);java.lang.reflect.Array.set(slots,0,slot);set(host,"internalInventory",slots);
  var bridge=new LegacyCraftingProvider(()->null,(appeng.api.networking.crafting.ICraftingProvider)host);var pattern=bridge.getAvailablePatterns().getFirst();
  ae2.api.stacks.AEKey key=fluid?AEFluidKey.of(net.minecraftforge.fluids.FluidRegistry.WATER):AEItemKey.of(new ItemStack(Items.IRON_INGOT));var counter=new KeyCounter();counter.add(key,7);
  set(host,"workingEnabled",false);assertFalse(bridge.pushPattern(pattern,new KeyCounter[]{counter},1));assertEquals(7,counter.get(key));
  set(host,"workingEnabled",true);assertTrue(bridge.pushPattern(pattern,new KeyCounter[]{counter},1));assertEquals(0,counter.get(key));
  ItemStack[] items=(ItemStack[])slotType.getMethod("getItemInputs").invoke(slot);if(!fluid)assertEquals(7,items[0].getCount());
  // Construct the real GT recipe with one deterministic vanilla ingredient; no recipe method is replaced.
  var recipeType=Class.forName("gregtech.api.recipes.Recipe");var recipe=RealPatternInventoryTest.unsafe().allocateInstance(recipeType);
  var ingredient=Class.forName("gregtech.api.recipes.ingredients.GTRecipeItemInput").getConstructor(ItemStack.class,int.class).newInstance(new ItemStack(Items.IRON_INGOT),7);
  set(recipe,"inputs",fluid?List.of():List.of(ingredient));set(recipe,"fluidInputs",fluid?List.of(Class.forName("gregtech.api.recipes.ingredients.GTRecipeFluidInput").getConstructor(net.minecraftforge.fluids.Fluid.class,int.class).newInstance(net.minecraftforge.fluids.FluidRegistry.WATER,7)):List.of());
  var matches=recipeType.getMethod("matches",boolean.class,List.class,List.class);
  assertEquals(true,matches.invoke(recipe,false,Arrays.asList(items),Arrays.asList((net.minecraftforge.fluids.FluidStack[])slotType.getMethod("getFluidInputs").invoke(slot))));if(!fluid)assertEquals(7,items[0].getCount());
  // Execute GT's final setupAndConsumeRecipeInputs with real dynamic handlers.
  var manualType=Class.forName(hostType.getName()+"$ManualInventory");var ctor=manualType.getDeclaredConstructors()[0];ctor.setAccessible(true);set(host,"manualInventory",ctor.newInstance(host));
  var circuit=Class.forName("gregtech.api.capability.impl.GhostCircuitItemStackHandler").getConstructor(Class.forName("gregtech.api.metatileentity.MetaTileEntity")).newInstance(host);set(host,"circuitInventory",circuit);
  Object handler=slotType.getMethod("getConsumableItemHandler").invoke(slot);Object tanks=slotType.getMethod("getConsumableFluidHandler").invoke(slot);
  var ctrlType=Class.forName(large?"gregtechlite.gtlitecore.common.metatileentity.multiblock.advanced.MultiblockAssembler":"gregtech.common.metatileentities.multi.electric.MetaTileEntityVacuumFreezer");Object ctrl=RealPatternInventoryTest.unsafe().allocateInstance(ctrlType);
  var output=new net.minecraftforge.items.ItemStackHandler(1);set(ctrl,"outputInventory",output);set(ctrl,"notifiedItemInputList",new ArrayList<>());set(ctrl,"notifiedFluidInputList",new ArrayList<>());
  set(ctrl,"outputFluidInventory",tanks);
  var energyType=Class.forName("gregtech.api.capability.IEnergyContainer");var storedEnergy=new java.util.concurrent.atomic.AtomicLong(1000000);Object energy=java.lang.reflect.Proxy.newProxyInstance(energyType.getClassLoader(),new Class<?>[]{energyType},(p,m,a)->m.getReturnType()==long.class?(m.getName().equals("getEnergyStored")?storedEnergy.get():large?524288L:1000000L):m.getReturnType()==boolean.class?false:0);set(ctrl,"energyContainer",energy);
  var config=Class.forName("gregtech.common.ConfigHolder").getField("machines").get(null);config.getClass().getField("enableMaintenance").setBoolean(config,false);
  var logicType=Class.forName("gregtech.api.capability.impl.MultiblockRecipeLogic");Object logic=RealPatternInventoryTest.unsafe().allocateInstance(large?Class.forName(ctrlType.getName()+"$LargeAssemblerRecipeLogic"):logicType);set(logic,"metaTileEntity",ctrl);if(large){set(logic,"this$0",ctrl);set(ctrl,"robotArmCasingTier",13);set(ctrl,"conveyorCasingTier",13);set(ctrl,"tier",13); }
  for(String field:new String[]{"ocParams","ocResult"})set(logic,field,Class.forName("gregtech.api.recipes.logic."+(field.equals("ocParams")?"OCParams":"OCResult")).getConstructor().newInstance());
  set(recipe,"duration",large?4000:20);set(recipe,"EUt",large?120L:8L);if(large){set(logic,"allowOverclocking",true);storedEnergy.set(16777216);}set(recipe,"outputs",List.of(new ItemStack(Items.GOLD_INGOT,2)));set(recipe,"fluidOutputs",List.of());
  Object empty=Class.forName("gregtech.api.recipes.chance.output.ChancedOutputList").getMethod("empty").invoke(null);set(recipe,"chancedOutputs",empty);set(recipe,"chancedFluidOutputs",empty);set(recipe,"recipePropertyStorage",Class.forName("gregtech.api.recipes.properties.RecipePropertyStorage").getField("EMPTY").get(null));
  var consume=Class.forName("gregtech.api.capability.impl.AbstractRecipeLogic").getDeclaredMethod("setupAndConsumeRecipeInputs",recipeType,net.minecraftforge.items.IItemHandlerModifiable.class,Class.forName("gregtech.api.capability.IMultipleTankHandler"));consume.setAccessible(true);
  assertTrue(Class.forName("gregtechlite.gtlitecore.api.capability.SingletonDualInputAdapter").isInstance(logic));
  set(ctrl,"multiblockParts",List.of(host));set(ctrl,"recipeMapWorkable",logic);set(logic,"parallelLimit",1);
  Object cache=Class.forName("it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap").getConstructor().newInstance();
  set(logic,"gtlitecore$dualInputRecipeCache",cache);
  // Compile and query a real RecipeMap; do not prepopulate candidate caches.
  var mapType=Class.forName("gregtech.api.recipes.RecipeMap");Object map=RealPatternInventoryTest.unsafe().allocateInstance(mapType);
  set(map,"recipeBuilderSample",Class.forName("gregtech.api.recipes.builders.SimpleRecipeBuilder").getConstructor().newInstance());set(map,"maxInputs",9);set(map,"maxOutputs",1);set(map,"maxFluidInputs",1);set(map,"lookup",Class.forName("gregtech.api.recipes.map.Branch").getConstructor().newInstance());set(map,"recipeByCategory",new HashMap<>());set(map,"fluidIngredientRoot",new WeakHashMap<>());set(map,"chanceFunction",mapType.getField("DEFAULT_CHANCE_FUNCTION").get(null));
  assertEquals(true,mapType.getMethod("compileRecipe",recipeType).invoke(map,recipe));set(logic,"recipeMap",map);set(ctrl,"recipeMap",map);

  var search=logicType.getDeclaredMethod("gtlitecore$trySearchNewRecipeDualInput");search.setAccessible(true);
  output.setStackInSlot(0,new ItemStack(Items.APPLE,64));
  assertEquals(false,search.invoke(logic),"Blocked output must not consume materials");
  assertEquals(true,matches.invoke(recipe,false,Arrays.asList((ItemStack[])slotType.getMethod("getItemInputs").invoke(slot)),Arrays.asList((net.minecraftforge.fluids.FluidStack[])slotType.getMethod("getFluidInputs").invoke(slot))));
  output.setStackInSlot(0,ItemStack.EMPTY);storedEnergy.set(0);
  assertEquals(false,search.invoke(logic),"Insufficient power must not consume");storedEnergy.set(1000000);
  assertEquals(true,search.invoke(logic));
  assertNull(consume.invoke(logic,recipe,handler,tanks),"A second consume cannot duplicate exhausted inputs");
assertEquals(0,((ItemStack[])slotType.getMethod("getItemInputs").invoke(slot)).length);
  assertEquals(0,((net.minecraftforge.fluids.FluidStack[])slotType.getMethod("getFluidInputs").invoke(slot)).length);
 }
}
