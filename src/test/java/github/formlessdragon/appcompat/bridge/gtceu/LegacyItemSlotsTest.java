package github.formlessdragon.appcompat.bridge.gtceu;
import appeng.util.item.AEItemStack;
import appeng.core.Api;
import appeng.api.storage.channels.IItemStorageChannel;
import io.netty.buffer.Unpooled;
import net.minecraft.init.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
class LegacyItemSlotsTest {
 @BeforeAll static void init() { Bootstrap.register(); }
 @Test void vanillaCountFailureAndLosslessCodec() {
  for (long n : new long[]{127,128,256,(long)Integer.MAX_VALUE+1,Long.MAX_VALUE}) {
   ItemStack input = new ItemStack(Items.IRON_INGOT, (int)Math.min(n,Integer.MAX_VALUE));
   var old = input.serializeNBT();
   if (n==128) { assertEquals(-128,old.getByte("Count")); assertTrue(new ItemStack(old).isEmpty()); }
   if (n==256) assertTrue(new ItemStack(old).isEmpty());
   var buf=Unpooled.buffer();
   try {
    ByteBufUtils.writeTag(buf,LegacyItemSlots.write(input,n));
    var tag=ByteBufUtils.readTag(buf);
    assertEquals(n,LegacyItemSlots.amount(tag));
    var gui=LegacyItemSlots.read(tag);
    assertFalse(gui.isEmpty()); assertEquals(Items.IRON_INGOT,gui.getItem());
    assertEquals((int)Math.min(n,Integer.MAX_VALUE),gui.getCount());
    assertEquals(0,buf.readableBytes());
   } finally { buf.release(); }
  }
 }
 @Test void outputGridPacketRestoresIdentityBeforeEmptinessCheck() throws Exception {
  for (int n:new int[]{127,128,256,Integer.MAX_VALUE}) {
   var buf=new net.minecraft.network.PacketBuffer(Unpooled.buffer());
   try {buf.writeItemStack(new ItemStack(Items.IRON_INGOT,n));buf.writeVarLong(n);
    var gui=buf.readItemStack();gui.setCount(1);
    assertFalse(gui.isEmpty());assertEquals(Items.IRON_INGOT,gui.getItem());assertEquals(n,buf.readVarLong());
   } finally {buf.release();}
  }
 }
 @Test void realAEChannelPacketAndNbtRoundTrip() {
  for(long n:new long[]{127,128,256,(long)Integer.MAX_VALUE+1,Long.MAX_VALUE}) {
   var source=AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT)); source.setStackSize(n);
   var buf=Unpooled.buffer();
   try { source.writeToPacket(buf);
    var result=Api.INSTANCE.storage().getStorageChannel(IItemStorageChannel.class).readFromPacket(buf);
    assertEquals(n,result.getStackSize()); assertFalse(result.createItemStack().isEmpty()); assertEquals(0,buf.readableBytes());
   } finally {buf.release();}
   var tag=new NBTTagCompound();source.writeToNBT(tag);
   assertEquals(n,AEItemStack.fromNBT(tag).getStackSize());
  }
 }
}
