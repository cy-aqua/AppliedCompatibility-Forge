package github.formlessdragon.appcompat.mixin.gt;

import appeng.api.storage.data.IAEItemStack;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAEItemSlot;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A simulated extraction must not touch the cached stack. The stocking slot answers with a throwaway
 * copy instead, so the cache keeps the amount the machine still has.
 */
@Mixin(remap = false, targets = "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingBus$ExportOnlyAEStockingItemSlot")
public abstract class MixinStockingItemSlot {

    @Inject(method = "extractItem", at = @At("HEAD"), cancellable = true)
    private void appcompat$simulateWithoutCacheChange(int slot, int amount, boolean simulate,
                                                      CallbackInfoReturnable<ItemStack> cir) {
        if (!simulate) {
            return;
        }
        ExportOnlyAEItemSlot copy = ((ExportOnlyAEItemSlot) (Object) this).copy();
        cir.setReturnValue(copy.extractItem(slot, amount, false));
    }
}