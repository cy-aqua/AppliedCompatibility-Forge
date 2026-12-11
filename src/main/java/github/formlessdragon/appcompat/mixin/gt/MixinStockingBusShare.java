package github.formlessdragon.appcompat.mixin.gt;

import org.spongepowered.asm.mixin.Mixin;

/**
 * GregTech shares a multiblock part between machines by default, which lets a stocking bus or hatch be
 * claimed by two controllers at once and then fight over the same slots. These parts keep their own
 * inventory per machine, so sharing is refused here and must be done with a mirror instead.
 */
@Mixin(remap = false, targets = "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingBus")
public abstract class MixinStockingBusShare {

    public boolean canPartShare() {
        return false;
    }
}