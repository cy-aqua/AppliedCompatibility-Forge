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
        // GregTech removes the controller from its notifiable handlers inside the very method that is
        // being cancelled here, so the leaving controller would stay on the notification list and keep
        // receiving updates. Doing it here keeps the set and the notification list in step.
        this.appcompat$dropNotifiable(leaving);
        return !trackers.isEmpty();
    }

    /**
     * Removes the leaving controller from every notifiable handler held by this part.
     * <p>
     * The handlers are found by walking the fields for anything that offers
     * {@code removeNotifiableMetaTileEntity}, which avoids depending on where GregTech keeps them and
     * keeps working when a subclass adds another handler.
     */
    private void appcompat$dropNotifiable(Object leaving) {
        if (leaving == null) {
            return;
        }
        for (Class<?> type = this.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                Object value;
                try {
                    field.setAccessible(true);
                    value = field.get(this);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    continue;
                }
                if (value == null) {
                    continue;
                }
                try {
                    value.getClass().getMethod("removeNotifiableMetaTileEntity",
                        gregtech.api.metatileentity.MetaTileEntity.class).invoke(value, leaving);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Not a notifiable handler; nothing to keep in step.
                }
            }
        }
    }
}