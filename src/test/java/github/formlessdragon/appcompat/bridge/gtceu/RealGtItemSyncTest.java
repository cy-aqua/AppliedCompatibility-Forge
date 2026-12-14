package github.formlessdragon.appcompat.bridge.gtceu;
import appeng.util.item.AEItemStack;
import appeng.api.storage.data.IAEItemStack;
import io.netty.buffer.Unpooled;
import net.minecraft.init.*;
import net.minecraft.item.ItemStack;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
class RealGtItemSyncTest {
 @BeforeAll static void init() { Bootstrap.register(); }
 @Test void actualGtSlotAndPacketReproduce() throws Exception {
  Class<?> slotType=Class.forName("gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAEItemSlot");
  Class<?> wrapped=Class.forName("gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack");
  for(int n:new int[]{127,128,256,1000,Integer.MAX_VALUE}) {
   Object slot=slotType.getConstructor().newInstance();
   slotType.getMethod("setTrigger",java.util.function.Consumer.class).invoke(slot,(java.util.function.Consumer<Integer>)x->{});
   var result=AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT));result.setStackSize(n);
   slotType.getMethod("setStack",IAEItemStack.class).invoke(slot,result);
   var stock=(IAEItemStack)slotType.getMethod("getStock").invoke(slot);
   assertEquals(wrapped,stock.getClass());assertEquals(n,stock.getStackSize());
   var buf=Unpooled.buffer();
   try { writeActualWidget(slot,buf);
    var packet=new net.minecraft.network.PacketBuffer(buf);
    assertEquals(1,packet.readVarInt());assertEquals(0,packet.readVarInt());assertFalse(packet.readBoolean());assertTrue(packet.readBoolean());
    Object received=wrapped.getMethod("fromPacket",io.netty.buffer.ByteBuf.class).invoke(null,buf);
    if(n==127) assertNotNull(received);else assertNull(received,"actual GT receiver loses byte Count: "+n);
   } finally {buf.release();}
  }
 }
 static void writeActualWidget(Object slot,io.netty.buffer.ByteBuf buf) throws Exception {
  var widget=Class.forName("gregtech.common.gui.widget.appeng.AEConfigWidget",true,slot.getClass().getClassLoader());
  var uf=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");uf.setAccessible(true);var unsafe=(sun.misc.Unsafe)uf.get(null);
  Object instance=unsafe.allocateInstance(widget.getClassLoader().loadClass("gregtech.common.gui.widget.appeng.AEItemConfigWidget"));
  var mapType=Class.forName("it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap");var map=mapType.getConstructor().newInstance();mapType.getMethod("put",int.class,Object.class).invoke(map,0,slot);
  var field=widget.getDeclaredField("changeMap");field.setAccessible(true);field.set(instance,map);
  var method=widget.getDeclaredMethod("lambda$detectAndSendChanges$0",net.minecraft.network.PacketBuffer.class);method.setAccessible(true);method.invoke(instance,new net.minecraft.network.PacketBuffer(buf));
 }
 @Test void lateRegistration() {
  var loader=new github.formlessdragon.appcompat.AppCompatLateMixinLoader();
  try(var in=getClass().getClassLoader().getResourceAsStream("github/formlessdragon/appcompat/AppCompatLateMixinLoader.class")) {
   var node=new org.objectweb.asm.tree.ClassNode();new org.objectweb.asm.ClassReader(in).accept(node,0);
   // MixinBooter 10.7 discovers ILateMixinLoader directly. An annotation queues it twice.
   assertTrue(node.interfaces.contains("zone/rong/mixinbooter/ILateMixinLoader"));
   if (node.invisibleAnnotations != null) for (var annotation : node.invisibleAnnotations)
    assertNotEquals("Lzone/rong/mixinbooter/MixinLoader;", annotation.desc);
  } catch(java.io.IOException ex) {throw new RuntimeException(ex);}
  assertEquals(java.util.List.of("appcompat.quantity.mixin.json", "appcompat.stocking.mixin.json", "appcompat.pattern-diagnostics.mixin.json"),loader.getMixinConfigs());
 }
 @Test void productionMixinMethodsOnActualGtSlotAndCodec() throws Exception {
  var loader=new java.net.URLClassLoader(new java.net.URL[]{java.nio.file.Path.of("../evidence/stage5-quantity-followup/gt-named-test-only.jar").toUri().toURL()},getClass().getClassLoader()) {
   protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
    if(!name.startsWith("gregtech.")) return super.loadClass(name,resolve);
    var found=findLoadedClass(name);if(found!=null)return found;
    try(var in=getResourceAsStream(name.replace('.','/')+".class")) {
     byte[] bytes=in.readAllBytes();
     if(name.endsWith(".WrappedItemStack")) bytes=applyProductionMethods(bytes);
     var c=defineClass(name,bytes,0,bytes.length);if(resolve)resolveClass(c);return c;
    }catch(Exception ex){throw new ClassNotFoundException(name,ex);}
   }
  };
  var slotType=loader.loadClass("gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAEItemSlot");
  var wrapped=loader.loadClass("gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack");
  for(long n:new long[]{127,128,256,1000,Integer.MAX_VALUE,(long)Integer.MAX_VALUE+1,Long.MAX_VALUE}) {
   var slot=slotType.getConstructor().newInstance();
   slotType.getMethod("setTrigger",java.util.function.Consumer.class).invoke(slot,(java.util.function.Consumer<Integer>)x->{});
   var result=AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT));result.setStackSize(Math.min(n,Integer.MAX_VALUE));
   slotType.getMethod("setStack",IAEItemStack.class).invoke(slot,result);
   var stock=(IAEItemStack)slotType.getMethod("getStock").invoke(slot);stock.setStackSize(n);
   var buf=Unpooled.buffer();try {
    stock.writeToPacket(buf);
    var received=(IAEItemStack)wrapped.getMethod("fromPacket",io.netty.buffer.ByteBuf.class).invoke(null,buf);
    assertNotNull(received);assertEquals(n,received.getStackSize());assertFalse(received.createItemStack().isEmpty());assertEquals(0,buf.readableBytes());
   }finally{buf.release();}
  }
 }
 // Test adapter only: merge the compiled production overwrite bodies and two entry hooks.
 // This does not emulate Mixin discovery, phase selection, or its verifier.
 static byte[] applyProductionMethods(byte[] bytes) throws Exception {
  var target=new org.objectweb.asm.tree.ClassNode();new org.objectweb.asm.ClassReader(bytes).accept(target,0);
  String owner=target.name, mixin="github/formlessdragon/appcompat/mixins/gtceu/MixinWrappedItemStack";
  var source=new org.objectweb.asm.tree.ClassNode();try(var in=RealGtItemSyncTest.class.getClassLoader().getResourceAsStream(mixin+".class")){new org.objectweb.asm.ClassReader(in).accept(source,0);}
  var mapped=new org.objectweb.asm.tree.ClassNode();source.accept(new org.objectweb.asm.commons.ClassRemapper(mapped,new org.objectweb.asm.commons.SimpleRemapper(mixin,owner)));
  for(var field:mapped.fields)if(field.name.startsWith("appcompat$"))target.fields.add(field);
  for(var method:mapped.methods)if(method.name.startsWith("appcompat$"))target.methods.add(method);
  for(var method:mapped.methods) {
   boolean overwrite=false;
   if(method.visibleAnnotations!=null)for(var a:method.visibleAnnotations)if(a.desc.endsWith("/Overwrite;"))overwrite=true;
   if(method.invisibleAnnotations!=null)for(var a:method.invisibleAnnotations)if(a.desc.endsWith("/Overwrite;"))overwrite=true;
   if(overwrite){target.methods.removeIf(m->m.name.equals(method.name)&&m.desc.equals(method.desc));target.methods.add(method);}
  }
  for(var method:target.methods) {
   if(method.name.equals("<init>"))for(var ins:method.instructions.toArray())if(ins.getOpcode()==org.objectweb.asm.Opcodes.RETURN){var hook=new org.objectweb.asm.tree.InsnList();hook.add(new org.objectweb.asm.tree.VarInsnNode(25,0));hook.add(new org.objectweb.asm.tree.VarInsnNode(25,1));hook.add(new org.objectweb.asm.tree.MethodInsnNode(182,"net/minecraft/item/ItemStack","getCount","()I",false));hook.add(new org.objectweb.asm.tree.InsnNode(133));hook.add(new org.objectweb.asm.tree.FieldInsnNode(181,owner,"appcompat$amount","J"));method.instructions.insertBefore(ins,hook);}
   if(method.name.equals("fromNBT")) {
    method.instructions.clear();method.tryCatchBlocks.clear();
    var h=method.instructions;String callback="org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    h.add(new org.objectweb.asm.tree.TypeInsnNode(187,callback));h.add(new org.objectweb.asm.tree.InsnNode(89));h.add(new org.objectweb.asm.tree.LdcInsnNode("offline"));h.add(new org.objectweb.asm.tree.InsnNode(4));h.add(new org.objectweb.asm.tree.MethodInsnNode(183,callback,"<init>","(Ljava/lang/String;Z)V",false));h.add(new org.objectweb.asm.tree.VarInsnNode(58,1));h.add(new org.objectweb.asm.tree.VarInsnNode(25,0));h.add(new org.objectweb.asm.tree.VarInsnNode(25,1));h.add(new org.objectweb.asm.tree.MethodInsnNode(184,owner,"appcompat$read","(Lnet/minecraft/nbt/NBTTagCompound;L"+callback+";)V",false));h.add(new org.objectweb.asm.tree.VarInsnNode(25,1));h.add(new org.objectweb.asm.tree.MethodInsnNode(182,callback,"getReturnValue","()Ljava/lang/Object;",false));h.add(new org.objectweb.asm.tree.TypeInsnNode(192,owner));h.add(new org.objectweb.asm.tree.InsnNode(176));
   }
  }
  var writer=new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_MAXS);target.accept(writer);return writer.toByteArray();
 }
}
