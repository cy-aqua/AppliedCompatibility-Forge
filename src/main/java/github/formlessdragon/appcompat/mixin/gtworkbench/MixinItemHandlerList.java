package github.formlessdragon.appcompat.mixin.gtworkbench;

import gregtech.api.capability.impl.ItemHandlerList;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;

/**
 * Fixes GregTech #2901 {@link ItemHandlerList#setStackInSlot(int, ItemStack)} voiding items when
 * writing to a non-{@link IItemHandlerModifiable} backing handler that rejects the replacement stack
 * (item:144 / Bug 28 C6).
 * <p>
 * Uses only public {@link #getBackingHandlers()} and {@link #getIndexOffset(IItemHandler)} — zero
 * fastutil references.
 */
@Mixin(value = ItemHandlerList.class, remap = false)
public abstract class MixinItemHandlerList {

    @Shadow
    public abstract int getSlots();

    @Shadow
    public abstract int getIndexOffset(IItemHandler handler);

    @Shadow
    public abstract Collection<IItemHandler> getBackingHandlers();

    @Inject(
        method = "setStackInSlot(ILnet/minecraft/item/ItemStack;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$setStackInSlotNoVoid(final int slot, final ItemStack stack, final CallbackInfo ci) {
        if (slot < 0 || slot >= this.getSlots()) {
            ci.cancel();
            return;
        }
        for (final IItemHandler handler : this.getBackingHandlers()) {
            final int offset = this.getIndexOffset(handler);
            if (offset < 0) {
                continue;
            }
            final int localSlot = slot - offset;
            if (localSlot < 0 || localSlot >= handler.getSlots()) {
                continue;
            }
            if (handler instanceof IItemHandlerModifiable modifiable) {
                modifiable.setStackInSlot(localSlot, stack);
            } else {
                // Non-modifiable handler: extract old, attempt insert, and restore old if completely rejected.
                final ItemStack extracted = handler.extractItem(localSlot, Integer.MAX_VALUE, false);
                if (stack != null && !stack.isEmpty()) {
                    final ItemStack remainder = handler.insertItem(localSlot, stack, false);
                    if (!remainder.isEmpty() && remainder.getCount() == stack.getCount() && !extracted.isEmpty()) {
                        handler.insertItem(localSlot, extracted, false);
                    }
                }
            }
            ci.cancel();
            return;
        }
        ci.cancel();
    }
}
