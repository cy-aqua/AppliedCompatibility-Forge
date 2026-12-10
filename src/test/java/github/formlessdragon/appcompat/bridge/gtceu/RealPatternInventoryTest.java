package github.formlessdragon.appcompat.bridge.gtceu;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.init.*;
import net.minecraftforge.fluids.*;
class RealPatternInventoryTest {
 static sun.misc.Unsafe unsafe() throws Exception {var f=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);return (sun.misc.Unsafe)f.get(null);}
 static void set(Object o,String name,Object value) throws Exception { Class<?> c=o.getClass();while(c!=null){try{var f=c.getDeclaredField(name);f.setAccessible(true);f.set(o,value);return;}catch(NoSuchFieldException ex){c=c.getSuperclass();}}throw new NoSuchFieldException(name);}
 @BeforeAll static void init(){Bootstrap.register();}
 @Test void actualSlotStoresItemsAndFluidsAndFluidHandlerConsumesBackingInventory() throws Exception {
  var type=Class.forName("gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch$PatternSlot");
  var slot=unsafe().allocateInstance(type);
  set(slot,"itemInventory",new ArrayList<ItemStack>());set(slot,"fluidInventory",new ArrayList<FluidStack>());
  var table=new net.minecraft.inventory.InventoryCrafting(new net.minecraft.inventory.Container(){public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer p){return false;}},2,1);
  table.setInventorySlotContents(0,new ItemStack(Items.IRON_INGOT,7));
  table.setInventorySlotContents(1,com.glodblock.github.common.item.fake.FakeFluids.packFluid2Packet(new FluidStack(FluidRegistry.WATER,1000)));
  assertEquals(true,type.getMethod("insertItemsAndFluids",net.minecraft.inventory.InventoryCrafting.class).invoke(slot,table));
  var items=(ItemStack[])type.getMethod("getItemInputs").invoke(slot);assertEquals(7,items[0].getCount());
  // GTLite returns references; GT recipe handlers consume this same backing storage.
  items[0].shrink(7);assertEquals(0,((ItemStack[])type.getMethod("getItemInputs").invoke(slot)).length);
  var tanks=(net.minecraftforge.fluids.capability.IFluidHandler)type.getMethod("getConsumableFluidHandler").invoke(slot);
  assertEquals(1000,tanks.drain(1000,false).amount);assertEquals(1000,((FluidStack[])type.getMethod("getFluidInputs").invoke(slot))[0].amount);
  assertEquals(1000,tanks.drain(1000,true).amount);assertEquals(0,((FluidStack[])type.getMethod("getFluidInputs").invoke(slot)).length);
 }
 @Test void productionOrderIsStableAndOverflowSafe() throws Exception {
  var instance=new github.formlessdragon.appcompat.mixins.gtceu.MixinStockingOrder(){};
  var method=github.formlessdragon.appcompat.mixins.gtceu.MixinStockingOrder.class.getDeclaredMethod("appcompat$descendingStock",appeng.api.storage.data.IItemList.class);method.setAccessible(true);
  var list=new appeng.util.item.ItemList();
  var a=appeng.util.item.AEItemStack.fromItemStack(new ItemStack(Items.APPLE));a.setStackSize(Long.MAX_VALUE);list.add(a);
  var b=appeng.util.item.AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT));b.setStackSize(1);list.add(b);
  var c=appeng.util.item.AEItemStack.fromItemStack(new ItemStack(Items.GOLD_INGOT));c.setStackSize(1);list.add(c);
  var expected=new ArrayList<appeng.api.storage.data.IAEItemStack>();for(var x:list)expected.add(x);expected.sort((x,y)->Long.compare(y.getStackSize(),x.getStackSize()));
  var it=(Iterator<?>)method.invoke(instance,list);for(var x:expected)assertSame(x,it.next());assertFalse(it.hasNext());
  assertFalse(((Iterator<?>)method.invoke(instance,new appeng.util.item.ItemList())).hasNext());
 }
}
