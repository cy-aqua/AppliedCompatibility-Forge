package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternSlotInspector;
import github.formlessdragon.appcompat.bridge.gtceu.PatternWakePolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the GTLite pattern input hatch awake while a pattern slot still holds material, and notifies
 * every controller sharing the hatch when order inputs change.
 * <p>
 * {@code shouldUpdate()} clears {@code justHadNewItems} when it reads it, so a push that could not go
 * through (output full, machine without power, another order still queued, or a second machine reading
 * after the first) left the material in the slot with nothing left to trigger a rescan.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchWake {

    @Inject(method = "shouldUpdate", at = @At("RETURN"), cancellable = true)
    private void appcompat$keepAwakeWhileSlotsHoldMaterial(CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        if (PatternWakePolicy.shouldWake(false, PatternSlotInspector.anySlotHoldsMaterial(this))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onOrderInputsChanged", at = @At("TAIL"))
    private void appcompat$notifySharedControllersOnOrderChange(boolean clearCache, CallbackInfo ci) {
        PatternSlotInspector.notifyTrackedControllers(this, clearCache);
    }
}
