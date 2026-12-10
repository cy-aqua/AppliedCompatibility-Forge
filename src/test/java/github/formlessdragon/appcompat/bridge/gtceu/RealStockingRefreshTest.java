package github.formlessdragon.appcompat.bridge.gtceu;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import appeng.api.storage.*;
import appeng.api.storage.data.*;
import net.minecraft.item.ItemStack;
import net.minecraft.init.*;
public class RealStockingRefreshTest {
 public static IMEMonitor monitor;
 @BeforeAll static void init(){Bootstrap.register();}
 static ClassLoader loader() throws Exception {
  return new java.net.URLClassLoader(new java.net.URL[]{java.nio.file.Path.of("../evidence/stage5-quantity-followup/gt-named-test-only.jar").toUri().toURL()},RealStockingRefreshTest.class.getClassLoader()) {
   protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
    if(!name.startsWith("gregtech."))return super.loadClass(name,resolve);
    var c=findLoadedClass(name);if(c!=null)return c;
    try(var in=findResource(name.replace('.','/')+".class").openStream()){
     byte[] bytes=in.readAllBytes();
     if(name.endsWith("MetaTileEntityMEStockingBus") || name.endsWith("MetaTileEntityMEStockingHatch"))bytes=adapt(bytes);
     c=defineClass(name,bytes,0,bytes.length);if(resolve)resolveClass(c);return c;
    }catch(Exception ex){throw new ClassNotFoundException(name,ex);}
   }
  };
 }
 static byte[] adapt(byte[] bytes) throws Exception {
  var target=new ClassNode();new ClassReader(bytes).accept(target,0);
  String mixin="github/formlessdragon/appcompat/mixins/gtceu/MixinStockingOrder";
  var source=new ClassNode();try(var in=RealStockingRefreshTest.class.getClassLoader().getResourceAsStream(mixin+".class")){new ClassReader(in).accept(source,ClassReader.EXPAND_FRAMES);}
  var mapped=new ClassNode();source.accept(new org.objectweb.asm.commons.ClassRemapper(mapped,new org.objectweb.asm.commons.SimpleRemapper(mixin,target.name)));
  for(var m:mapped.methods)if(!m.name.equals("<init>"))target.methods.add(m);
  int hooks=0;
  for(var m:target.methods)if(m.name.equals("refreshList"))for(var ins:m.instructions.toArray())if(ins instanceof MethodInsnNode call && call.owner.equals("appeng/api/storage/data/IItemList") && call.name.equals("iterator")){
   var h=new InsnList();h.add(new VarInsnNode(25,0));h.add(new InsnNode(95));m.instructions.insertBefore(ins,h);
   m.instructions.set(ins,new MethodInsnNode(183,target.name,"appcompat$descendingStock","(Lappeng/api/storage/data/IItemList;)Ljava/util/Iterator;",false));hooks++;
  }
  assertEquals(1,hooks);
  // Boundary fixtures only: original refresh, clearInventory and real slot implementations run unchanged.
  var get=new MethodNode(4,"getMonitor","()Lappeng/api/storage/IMEMonitor;",null,null);
  get.instructions.add(new FieldInsnNode(178,"github/formlessdragon/appcompat/bridge/gtceu/RealStockingRefreshTest","monitor","Lappeng/api/storage/IMEMonitor;"));get.instructions.add(new InsnNode(176));target.methods.add(get);
  var action=new MethodNode(4,"getActionSource","()Lappeng/api/networking/security/IActionSource;",null,null);action.instructions.add(new InsnNode(1));action.instructions.add(new InsnNode(176));target.methods.add(action);
  var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);target.accept(w);return w.toByteArray();
 }
 static Object invoke(Object o,String name) throws Exception {Class<?> c=o.getClass();while(c!=null){try{var m=c.getDeclaredMethod(name);m.setAccessible(true);return m.invoke(o);}catch(NoSuchMethodException ex){c=c.getSuperclass();}}throw new NoSuchMethodException(name);}
 @Test void actualItemRefreshSelectsSixteenAndClearsEmptyNetwork() throws Exception {run(false);}
 @Test void actualFluidRefreshSelectsSixteenAndClearsEmptyNetwork() throws Exception {run(true);}
 static void run(boolean fluid) throws Exception {
  var cl=loader();String name="gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStocking"+(fluid?"Hatch":"Bus");
  var machine=RealPatternInventoryTest.unsafe().allocateInstance(cl.loadClass(name));
  RealPatternInventoryTest.set(machine,"autoPullTest",(java.util.function.Predicate<Object>)s->true);
  IItemList list=fluid?new appeng.fluids.util.FluidList():new appeng.util.item.ItemList();
  int i=0;
  for(var item:net.minecraft.item.Item.REGISTRY){
   if(item==net.minecraft.init.Items.AIR)continue;
   IAEStack stack;
   if(fluid){var f=new net.minecraftforge.fluids.Fluid("appcompat_test_"+i,new net.minecraft.util.ResourceLocation("test:a"),new net.minecraft.util.ResourceLocation("test:b"));net.minecraftforge.fluids.FluidRegistry.registerFluid(f);stack=appeng.fluids.util.AEFluidStack.fromFluidStack(new net.minecraftforge.fluids.FluidStack(f,1));}
   else stack=appeng.util.item.AEItemStack.fromItemStack(new ItemStack(item));
   stack.setStackSize(i==23?Long.MAX_VALUE:i>=20?100:i+1);list.add(stack);if(++i==24)break;
  }
  final IItemList inventory=list;
  monitor=(IMEMonitor)java.lang.reflect.Proxy.newProxyInstance(cl,new Class<?>[]{IMEMonitor.class},(p,m,args)->switch(m.getName()){
   case "getStorageList"->inventory;
   case "extractItems"->((IAEStack)args[0]).copy().setStackSize(Math.min(((IAEStack)args[0]).getStackSize(),Integer.MAX_VALUE));
   default->null;
  });
  invoke(machine,"refreshList");
  Object handler=invoke(machine,fluid?"getAEFluidHandler":"getAEItemHandler");Object[] slots=(Object[])invoke(handler,"getInventory");
  assertEquals(16,slots.length);
  var expected=new ArrayList<IAEStack>();for(Object s:list)expected.add((IAEStack)s);expected.sort((a,b)->Long.compare(b.getStackSize(),a.getStackSize()));
  for(i=0;i<16;i++){IAEStack cfg=(IAEStack)invoke(slots[i],"getConfig");assertNotNull(cfg);assertEquals(1,cfg.getStackSize());if(fluid)assertEquals(((IAEFluidStack)expected.get(i)).getFluid(),((IAEFluidStack)cfg).getFluid());else assertTrue(((IAEItemStack)expected.get(i)).isSameType((IAEItemStack)cfg));}
  // Filtering still belongs to GT: reject the largest candidate and refill to sixteen.
  final IAEStack rejected=expected.get(0);
  RealPatternInventoryTest.set(machine,"autoPullTest",(java.util.function.Predicate<Object>)x->fluid
   ? ((net.minecraftforge.fluids.FluidStack)x).getFluid()!=((IAEFluidStack)rejected).getFluid()
   : !((IAEItemStack)rejected).isSameType((ItemStack)x));
  invoke(machine,"refreshList");
  for(i=0;i<16;i++){IAEStack cfg=(IAEStack)invoke(slots[i],"getConfig");assertNotNull(cfg);if(fluid)assertEquals(((IAEFluidStack)expected.get(i+1)).getFluid(),((IAEFluidStack)cfg).getFluid());else assertTrue(((IAEItemStack)expected.get(i+1)).isSameType((IAEItemStack)cfg));}
  // Reject all valid types: GT must clear stale configurations and stocks.
  RealPatternInventoryTest.set(machine,"autoPullTest",(java.util.function.Predicate<Object>)x->false);
  invoke(machine,"refreshList");for(Object slot:slots)assertNull(invoke(slot,"getConfig"));
  monitor=null;invoke(machine,"refreshList");for(Object slot:slots){assertNull(invoke(slot,"getConfig"));assertNull(invoke(slot,"getStock"));}
 }
}
