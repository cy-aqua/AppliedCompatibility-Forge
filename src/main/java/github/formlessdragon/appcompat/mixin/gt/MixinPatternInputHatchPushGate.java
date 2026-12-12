package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternSlotInspector;
import github.formlessdragon.appcompat.bridge.gtceu.PushGatePolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refuses new orders while every valid controller behind this hatch (and its mirrors) is stopped or
 * not formed.
 * <p>
 * Allows the push as soon as at least one valid controller on the hatch or any bound mirror (including
 * shared controllers) is formed and running, or when no valid controller is attached yet.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchPushGate {

    @Inject(method = "pushPattern", at = @At("HEAD"), cancellable = true)
    private void appcompat$refuseWhenEveryControllerIsStopped(
        appeng.api.networking.crafting.ICraftingPatternDetails pattern,
        net.minecraft.inventory.InventoryCrafting crafting,
        CallbackInfoReturnable<Boolean> cir) {
        int[] counts = PatternSlotInspector.countControllers(this);
        if (!PushGatePolicy.allowsPush(counts[0], counts[1])) {
            cir.setReturnValue(false);
        }
    }
}
