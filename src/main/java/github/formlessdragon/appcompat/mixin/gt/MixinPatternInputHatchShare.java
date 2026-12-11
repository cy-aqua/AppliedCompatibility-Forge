package github.formlessdragon.appcompat.mixin.gt;

import org.spongepowered.asm.mixin.Mixin;

/**
 * The concrete pattern input hatch keeps refund material and a per-part pattern slot, so two
 * controllers sharing it would interleave their pushes and wake flags; parallel machines are meant to
 * use a mirror bound to a master instead.
 */
@Mixin(remap = false, targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchShare {

    public boolean canPartShare() {
        return false;
    }
}