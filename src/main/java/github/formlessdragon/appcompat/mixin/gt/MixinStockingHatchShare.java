package github.formlessdragon.appcompat.mixin.gt;

import org.spongepowered.asm.mixin.Mixin;

/** The hatch half of {@link MixinStockingBusShare}: a stocking hatch belongs to one controller only. */
@Mixin(remap = false, targets = "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingHatch")
public abstract class MixinStockingHatchShare {

    public boolean canPartShare() {
        return false;
    }
}