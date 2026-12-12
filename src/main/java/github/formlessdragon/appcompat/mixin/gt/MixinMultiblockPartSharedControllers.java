package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.SharedControllerAccess;
import github.formlessdragon.appcompat.bridge.gtceu.SharedControllerTracker;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a shared multiblock part attached to every controller that uses it.
 * <p>
 * GregTech stores a single {@code controllerTile}, so when one of two machines sharing a bus breaks,
 * the detach clears the field and the surviving machine silently loses its part. The whole set is
 * tracked instead: a controller leaving while others remain is dropped from the set, the part is
 * pointed back at a controller that still runs and the original detach is cancelled; only the last
 * controller leaving runs the vanilla path.
 */
@Mixin(remap = false,
    targets = "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiblockPart")
public abstract class MixinMultiblockPartSharedControllers implements SharedControllerAccess {

    @Unique
    private SharedControllerTracker appcompat$trackers;

    @Shadow(remap = false)
    private MultiblockControllerBase controllerTile;

    @Shadow(remap = false)
    private BlockPos controllerPos;

    @Override
    public SharedControllerTracker appcompat$trackers() {
        if (this.appcompat$trackers == null) {
            this.appcompat$trackers = new SharedControllerTracker();
        }
        return this.appcompat$trackers;
    }

    @Inject(method = "addToMultiBlock", at = @At("HEAD"), remap = false)
    private void appcompat$rememberController(MultiblockControllerBase controller, CallbackInfo ci) {
        this.appcompat$trackers().attach(controller);
    }

    @Inject(method = "removeFromMultiBlock", at = @At("HEAD"), cancellable = true, remap = false)
    private void appcompat$keepOtherControllers(MultiblockControllerBase controller, CallbackInfo ci) {
        if (this.appcompat$detachKeepingOthers(controller)) {
            ci.cancel();
        }
    }

    @Override
    public boolean appcompat$detachKeepingOthers(Object leaving) {
        SharedControllerTracker trackers = this.appcompat$trackers();
        if (trackers.size() <= 1) {
            trackers.detach(leaving);
            return false;
        }
        if (!trackers.detach(leaving)) {
            return false;
        }
        Object next = trackers.currentController(leaving);
        if (next instanceof MultiblockControllerBase fallback) {
            this.controllerTile = fallback;
            this.controllerPos = fallback.getPos();
        }
        return !trackers.isEmpty();
    }
}