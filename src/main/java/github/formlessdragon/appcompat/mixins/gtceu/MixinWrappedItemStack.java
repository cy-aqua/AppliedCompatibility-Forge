package github.formlessdragon.appcompat.mixins.gtceu;
import appeng.api.storage.data.IAEItemStack;
import github.formlessdragon.appcompat.bridge.gtceu.LegacyItemSlots;
import io.netty.buffer.ByteBuf;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Pseudo
@Mixin(targets="gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack", remap=false)
public abstract class MixinWrappedItemStack implements IAEItemStack {
    @Shadow ItemStack delegate;
    @Unique private long appcompat$amount;
    @Inject(method="<init>", at=@At("RETURN"))
    private void appcompat$init(ItemStack stack, CallbackInfo ci) { appcompat$amount = stack.getCount(); }
    @Inject(method="getAEStack", at=@At("RETURN"))
    private void appcompat$ae(CallbackInfoReturnable<appeng.util.item.AEItemStack> cir) { if (cir.getReturnValue() != null) cir.getReturnValue().setStackSize(appcompat$amount); }
    /** @author AppCompat @reason Keep legacy quantities out of byte Count. */
    @Overwrite public long getStackSize() { return appcompat$amount; }
    /** @author AppCompat @reason Preserve long quantities while keeping vanilla stacks representable. */
    @Overwrite public IAEItemStack setStackSize(long amount) {
        appcompat$amount = Math.max(0, amount);
        delegate.setCount((int)Math.min(appcompat$amount, Integer.MAX_VALUE));
        return this;
    }
    /** @author AppCompat @reason Preserve long quantities. */
    @Overwrite public void incStackSize(long amount) { setStackSize(amount > 0 && appcompat$amount > Long.MAX_VALUE - amount ? Long.MAX_VALUE : appcompat$amount + amount); }
    /** @author AppCompat @reason Preserve long quantities. */
    @Overwrite public void decStackSize(long amount) { setStackSize(appcompat$amount - amount); }
    /** @author AppCompat @reason Preserve long quantities. */
    @Overwrite public void add(IAEItemStack stack) { incStackSize(stack.getStackSize()); }
    /** @author AppCompat @reason Reset both representations. */
    @Overwrite public IAEItemStack reset() { return setStackSize(0); }
    @Inject(method="copy", at=@At("RETURN"))
    private void appcompat$copy(CallbackInfoReturnable<IAEItemStack> cir) { cir.getReturnValue().setStackSize(appcompat$amount); }
    @Inject(method="setCachedItemStack", at=@At("RETURN"))
    private void appcompat$cache(ItemStack stack, CallbackInfo ci) { appcompat$amount = stack.getCount(); }
    /** @author AppCompat @reason Avoid narrowing long to negative int. */
    @Overwrite public ItemStack getCachedItemStack(long amount) { ItemStack stack = delegate.copy(); stack.setCount((int)Math.min(Math.max(0,amount),Integer.MAX_VALUE)); return stack; }
    /** @author AppCompat @reason Persist an independent long quantity. */
    @Overwrite public void writeToNBT(NBTTagCompound tag) { tag.merge(LegacyItemSlots.write(delegate, appcompat$amount)); }
    /** @author AppCompat @reason Use the same lossless codec for GUI sync and saves. */
    @Overwrite public void writeToPacket(ByteBuf data) { ByteBufUtils.writeTag(data, LegacyItemSlots.write(delegate, appcompat$amount)); }
    @Inject(method="fromNBT", at=@At("HEAD"), cancellable=true)
    private static void appcompat$read(NBTTagCompound tag, CallbackInfoReturnable<Object> cir) {
        if (tag == null) { cir.setReturnValue(null); return; }
        // Invoke the target's factory without linking optional GT classes at bootstrap.
        try {
            Class<?> type = Class.forName("gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack");
            IAEItemStack stack = (IAEItemStack)type.getMethod("fromItemStack", ItemStack.class).invoke(null, LegacyItemSlots.read(tag));
            if (stack != null) stack.setStackSize(LegacyItemSlots.amount(tag));
            cir.setReturnValue(stack);
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
    }
}
