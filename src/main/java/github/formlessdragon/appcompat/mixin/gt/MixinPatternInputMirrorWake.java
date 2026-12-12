package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternSlotInspector;
import github.formlessdragon.appcompat.bridge.gtceu.PatternWakePolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps a GTLite pattern input mirror awake while its bound master hatch still holds material, and
 * forwards input notifications to every controller sharing the mirror.
 * <p>
 * {@code PartMachineMECraftingPatternInputMirror.shouldUpdate()} clears {@code justHadNewItems} on
 * read, so if a mirrored multiblock was busy, output-full, or not yet linked to its master on chunk
 * load, the mirror stopped waking even though the master's slots still held pending material.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputMirror")
public abstract class MixinPatternInputMirrorWake {

    @Inject(method = "shouldUpdate", at = @At("RETURN"), cancellable = true)
    private void appcompat$keepMirrorAwakeWhileMasterHoldsMaterial(CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        if (PatternWakePolicy.shouldWake(false, PatternSlotInspector.mirrorMasterHoldsMaterial(this))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onMasterInputsChanged", at = @At("TAIL"))
    private void appcompat$notifySharedMirrorControllers(boolean clearCache, CallbackInfo ci) {
        PatternSlotInspector.notifyTrackedControllers(this, clearCache);
    }
}
