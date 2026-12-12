package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.SharedControllerAccess;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops a stocking part from wiping its configuration when only one of several machines leaves.
 * <p>
 * Its own {@code removeFromMultiBlock} runs {@code clearConfig()} when auto-pull is on, which throws
 * away the configuration the surviving machine is still using. The part is only handed to the vanilla
 * path when the last controller leaves.
 */
@Mixin(remap = false, targets = "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingHatch")
public abstract class MixinStockingHatchSharedControllers {

    @Inject(method = "removeFromMultiBlock", at = @At("HEAD"), cancellable = true, remap = false)
    private void appcompat$skipClearConfigWhileShared(MultiblockControllerBase controller, CallbackInfo ci) {
        if (!(this instanceof SharedControllerAccess access)) {
            return;
        }
        if (access.appcompat$detachKeepingOthers(controller)) {
            ci.cancel();
        }
    }
}