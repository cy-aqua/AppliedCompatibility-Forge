package github.formlessdragon.appcompat.bridge.gtceu;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
class ExactMaterialRegistryTest {
 @Test void initializeActualMaterialRegistry() throws Exception {
  net.minecraft.init.Bootstrap.register();
  Class.forName("gregtech.api.GregTechAPI").getField("markerMaterialRegistry").set(null,Class.forName("gregtech.api.unification.material.registry.MarkerMaterialRegistry").getMethod("getInstance").invoke(null));
  var manager=Class.forName("gregtech.core.unification.material.internal.MaterialRegistryManager").getMethod("getInstance").invoke(null);
  Class.forName("gregtech.api.GregTechAPI").getField("materialManager").set(null,manager);
  manager.getClass().getMethod("unfreezeRegistries").invoke(manager);
  Class.forName("gregtech.api.unification.material.Materials").getMethod("register").invoke(null);
  var registry=gregtech.api.GregTechAPI.materialManager.getRegistry("gregtech");
  var plate=new gregtech.api.items.materialitem.MetaPrefixItem(registry,gregtech.api.unification.ore.OrePrefix.plate);
  plate.setRegistryName("gregtech","meta_plate");net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(plate);plate.registerSubItems();plate.registerOreDict();
  var doubles=new gregtech.api.items.materialitem.MetaPrefixItem(registry,gregtech.api.unification.ore.OrePrefix.plateDouble);
  doubles.setRegistryName("gregtech","meta_plate_double");net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(doubles);doubles.registerSubItems();doubles.registerOreDict();
  var meta=new gregtech.common.items.MetaItem1();meta.setRegistryName("gregtech","meta_item_1");net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(meta);
  gregtech.common.items.MetaItems.NEUTRON_REFLECTOR=meta.addItem(497,"neutron_reflector");
  var tin=new net.minecraftforge.fluids.Fluid("tin_alloy",new net.minecraft.util.ResourceLocation("test:tin"),new net.minecraft.util.ResourceLocation("test:tin"));net.minecraftforge.fluids.FluidRegistry.registerFluid(tin);
  gregtech.api.unification.material.Materials.TinAlloy.getProperty(gregtech.api.unification.material.properties.PropertyKey.FLUID).store(gregtech.api.fluids.store.FluidStorageKeys.LIQUID,tin);
  Class.forName("gregtech.api.GregTechAPI").getField("moduleManager").set(null,Class.forName("gregtech.modules.ModuleManager").getMethod("getInstance").invoke(null));
  registerActualNeutronBlock();
  var inputs=java.util.List.of(new net.minecraft.item.ItemStack(plate,10,310),new net.minecraft.item.ItemStack(doubles,40,10),new net.minecraft.item.ItemStack(doubles,20,396));
  var recipe=gregtech.api.recipes.RecipeMaps.ASSEMBLER_RECIPES.findRecipe(524288,inputs,java.util.List.of(new net.minecraftforge.fluids.FluidStack(tin,46080)));
  assertNotNull(recipe);assertEquals(120,recipe.getEUt());assertEquals(4000,recipe.getDuration());assertEquals(497,recipe.getOutputs().get(0).getMetadata());
  executeExactSavedChain(recipe,plate,doubles,tin);
  var materialType=Class.forName("gregtech.api.unification.material.Materials");
  for(String name:new String[]{"Ruridit","Beryllium","TungstenCarbide","TinAlloy"})assertNotNull(materialType.getField(name).get(null));
 }

 static void executeExactSavedChain(gregtech.api.recipes.Recipe recipe,net.minecraft.item.Item plate,net.minecraft.item.Item doubles,net.minecraftforge.fluids.Fluid tin) throws Exception {
  LegacyCraftingBridgeTest.init();ExactAssemblerStateTest.initStates();
  try {
   var inputs=java.util.List.of(new net.minecraft.item.ItemStack(plate,1,310),new net.minecraft.item.ItemStack(doubles,4,10),new net.minecraft.item.ItemStack(doubles,2,396));
   var pattern=new net.minecraft.item.ItemStack(net.minecraft.init.Items.PAPER);
   var keys=new java.util.ArrayList<ae2.api.stacks.GenericStack>();for(var stack:inputs)keys.add(new ae2.api.stacks.GenericStack(ae2.api.stacks.AEItemKey.of(stack),stack.getCount()));keys.add(new ae2.api.stacks.GenericStack(ae2.api.stacks.AEFluidKey.of(tin),4608));
   ae2.crafting.pattern.AEProcessingPattern.encode(pattern,keys,java.util.List.of(new ae2.api.stacks.GenericStack(ae2.api.stacks.AEItemKey.of(recipe.getOutputs().get(0)),1)));
   var details=LegacyPatternDetails.decode(pattern,null);
   var hostType=Class.forName("gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch");Object host=RealPatternInventoryTest.unsafe().allocateInstance(hostType);
   RealPatternPushTest.set(host,"aeProxy",RealPatternInventoryTest.unsafe().allocateInstance(RealPatternPushTest.ActiveProxy.class));RealPatternPushTest.set(host,"workingEnabled",true);RealPatternPushTest.set(host,"mirrors",new java.util.ArrayList<>());RealPatternPushTest.set(host,"_supportFluids",true);
   var slotType=Class.forName(hostType.getName()+"$PatternSlot");Object slot=RealPatternInventoryTest.unsafe().allocateInstance(slotType);RealPatternPushTest.set(slot,"this$0",host);RealPatternPushTest.set(slot,"itemInventory",new java.util.ArrayList<>());RealPatternPushTest.set(slot,"fluidInventory",new java.util.ArrayList<>());
   var lazy=Class.forName("kotlin.Lazy");RealPatternPushTest.set(slot,"patternDetails$delegate",java.lang.reflect.Proxy.newProxyInstance(lazy.getClassLoader(),new Class<?>[]{lazy},(p,m,a)->m.getName().equals("getValue")?details:true));
   Object slots=java.lang.reflect.Array.newInstance(slotType,36);java.lang.reflect.Array.set(slots,0,slot);RealPatternPushTest.set(host,"internalInventory",slots);
   var manual=Class.forName(hostType.getName()+"$ManualInventory").getDeclaredConstructors()[0];manual.setAccessible(true);RealPatternPushTest.set(host,"manualInventory",manual.newInstance(host));
   RealPatternPushTest.set(host,"circuitInventory",new gregtech.api.capability.impl.GhostCircuitItemStackHandler((gregtech.api.metatileentity.MetaTileEntity)host));
   var bridge=new LegacyCraftingProvider(()->null,(appeng.api.networking.crafting.ICraftingProvider)host);var advertised=bridge.getAvailablePatterns().getFirst();
   for(int n=0;n<10;n++){var counter=new ae2.api.stacks.KeyCounter();for(var k:keys)counter.add(k.what(),k.amount());assertTrue(bridge.pushPattern(advertised,new ae2.api.stacks.KeyCounter[]{counter},1));for(var k:keys)assertEquals(0,counter.get(k.what()));}
   for(var stored:(net.minecraft.item.ItemStack[])slotType.getMethod("getItemInputs").invoke(slot))assertEquals(stored.getItem()==plate?10:stored.getMetadata()==10?40:20,stored.getCount());assertEquals(46080,((net.minecraftforge.fluids.FluidStack[])slotType.getMethod("getFluidInputs").invoke(slot))[0].amount);
   var ctrlType=Class.forName("gregtechlite.gtlitecore.common.metatileentity.multiblock.advanced.MultiblockAssembler");Object ctrl=RealPatternInventoryTest.unsafe().allocateInstance(ctrlType);var logicType=Class.forName(ctrlType.getName()+"$LargeAssemblerRecipeLogic");Object logic=RealPatternInventoryTest.unsafe().allocateInstance(logicType);
   RealPatternPushTest.set(logic,"this$0",ctrl);RealPatternPushTest.set(logic,"metaTileEntity",ctrl);RealPatternPushTest.set(logic,"allowOverclocking",true);for(String name:new String[]{"robotArmCasingTier","conveyorCasingTier","tier"})RealPatternPushTest.set(ctrl,name,13);
   for(String field:new String[]{"ocParams","ocResult"})RealPatternPushTest.set(logic,field,Class.forName("gregtech.api.recipes.logic."+(field.equals("ocParams")?"OCParams":"OCResult")).getConstructor().newInstance());
   var output=new net.minecraftforge.items.ItemStackHandler(1);RealPatternPushTest.set(ctrl,"outputInventory",output);RealPatternPushTest.set(ctrl,"outputFluidInventory",new gregtech.api.capability.impl.FluidTankList(false,new net.minecraftforge.fluids.IFluidTank[0]));RealPatternPushTest.set(ctrl,"notifiedItemInputList",new java.util.ArrayList<>());RealPatternPushTest.set(ctrl,"notifiedFluidInputList",new java.util.ArrayList<>());RealPatternPushTest.set(ctrl,"multiblockParts",java.util.List.of(host));RealPatternPushTest.set(ctrl,"recipeMapWorkable",logic);RealPatternPushTest.set(ctrl,"recipeMap",gregtech.api.recipes.RecipeMaps.ASSEMBLER_RECIPES);RealPatternPushTest.set(logic,"recipeMap",gregtech.api.recipes.RecipeMaps.ASSEMBLER_RECIPES);RealPatternPushTest.set(logic,"gtlitecore$dualInputRecipeCache",new it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap<>());
   var energyType=Class.forName("gregtech.api.capability.IEnergyContainer");Object energy=java.lang.reflect.Proxy.newProxyInstance(energyType.getClassLoader(),new Class<?>[]{energyType},(p,m,a)->m.getReturnType()==long.class?(m.getName().equals("getEnergyStored")?16777216L:m.getName().contains("Amperage")?1L:524288L):m.getReturnType()==boolean.class?false:0);RealPatternPushTest.set(ctrl,"energyContainer",energy);
   RealPatternPushTest.set(ctrl,"notifiedItemOutputList",new java.util.ArrayList<>());RealPatternPushTest.set(ctrl,"notifiedFluidOutputList",new java.util.ArrayList<>());
   var cfg=gregtech.common.ConfigHolder.machines;boolean old=cfg.enableMaintenance;cfg.enableMaintenance=false;
   try {RealPatternPushTest.set(logic,"invalidInputsForRecipes",true);var gate=Class.forName("gregtech.api.capability.impl.AbstractRecipeLogic").getDeclaredMethod("shouldSearchForRecipes");gate.setAccessible(true);assertEquals(true,gate.invoke(logic),"Actual shouldUpdate must awaken the real search gate");var search=Class.forName("gregtech.api.capability.impl.MultiblockRecipeLogic").getDeclaredMethod("trySearchNewRecipe");search.setAccessible(true);search.invoke(logic);assertEquals(0,((net.minecraft.item.ItemStack[])slotType.getMethod("getItemInputs").invoke(slot)).length);assertEquals(0,((net.minecraftforge.fluids.FluidStack[])slotType.getMethod("getFluidInputs").invoke(slot)).length);}finally{cfg.enableMaintenance=old;}
  }finally{LegacyCraftingBridgeTest.restoreSide();}
 }
 static void registerActualNeutronBlock() throws Exception {
  var node=new org.objectweb.asm.tree.ClassNode();try(var z=new java.util.zip.ZipFile("../gtlite-minimal-test/stage5/full/mods/gregtech-1.12.2-master-#2901.jar")){new org.objectweb.asm.ClassReader(z.getInputStream(z.getEntry("gregtech/loaders/recipe/chemistry/AssemblerRecipeLoader.class"))).accept(node,0);}
  org.objectweb.asm.tree.MethodNode found=null;org.objectweb.asm.tree.AbstractInsnNode begin=null;
  for(var m:node.methods)for(var ins:m.instructions.toArray())if(ins instanceof org.objectweb.asm.tree.FieldInsnNode f && f.name.equals("Ruridit")){found=m;begin=ins;break;}
  while(!(begin instanceof org.objectweb.asm.tree.FieldInsnNode f && f.owner.equals("gregtech/api/recipes/RecipeMaps") && f.name.equals("ASSEMBLER_RECIPES")))begin=begin.getPrevious();
  var out=new org.objectweb.asm.tree.ClassNode();out.version=52;out.access=1;out.name="appcompat/fixture/NeutronRegistration";out.superName="java/lang/Object";
  var method=new org.objectweb.asm.tree.MethodNode(9,"register","()V",null,null);var labels=new java.util.HashMap<org.objectweb.asm.tree.LabelNode,org.objectweb.asm.tree.LabelNode>();
  for(var ins=begin;ins!=null;ins=ins.getNext()){if(ins instanceof org.objectweb.asm.tree.LabelNode l)labels.put(l,new org.objectweb.asm.tree.LabelNode());}
  for(var ins=begin;ins!=null;ins=ins.getNext()){if(!(ins instanceof org.objectweb.asm.tree.FrameNode))method.instructions.add(ins.clone(labels));}
  out.methods.add(method);var writer=new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_MAXS);out.accept(writer);byte[] bytes=writer.toByteArray();
  Class<?> type=new ClassLoader(ExactMaterialRegistryTest.class.getClassLoader()){Class<?> define(){return defineClass("appcompat.fixture.NeutronRegistration",bytes,0,bytes.length);}}.define();type.getMethod("register").invoke(null);
 }
}
