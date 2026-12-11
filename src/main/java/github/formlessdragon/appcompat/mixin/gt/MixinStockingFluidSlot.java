package github.formlessdragon.appcompat.mixin.gt;

import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAEFluidSlot;
import net.minecraftforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A drain without {@code doDrain} must leave the cached fluid alone; the stocking hatch answers from a
 * copy so a query does not empty the cache the machine reports.
 */
@Mixin(remap = false, targets = "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingHatch$ExportOnlyAEStockingFluidSlot")
public abstract class MixinStockingFluidSlot {

    @Inject(method = "drain(IZ)Lnet/minecraftforge/fluids/FluidStack;", at = @At("HEAD"), cancellable = true)
    private void appcompat$simulateWithoutCacheChange(int amount, boolean doDrain,
                                                      CallbackInfoReturnable<FluidStack> cir) {
        if (doDrain) {
            return;
        }
        ExportOnlyAEFluidSlot copy = ((ExportOnlyAEFluidSlot) (Object) this).copy();
        cir.setReturnValue(copy.drain(amount, false));
    }
}