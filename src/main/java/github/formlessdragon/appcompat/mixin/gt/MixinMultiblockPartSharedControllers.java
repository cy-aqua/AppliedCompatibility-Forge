package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternSlotInspector;
import github.formlessdragon.appcompat.bridge.gtceu.SharedControllerAccess;
import github.formlessdragon.appcompat.bridge.gtceu.SharedControllerTracker;
import gregtech.api.capability.INotifiableHandler;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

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
        MultiblockControllerBase fallback = null;
        for (Object candidate : java.util.List.copyOf(trackers.controllers())) {
            if (!PatternSlotInspector.isControllerValid(candidate)) {
                trackers.detach(candidate);
                continue;
            }
            if (fallback == null && candidate instanceof MultiblockControllerBase valid) {
                fallback = valid;
            }
        }
        if (fallback == null) {
            return false;
        }
        this.controllerTile = fallback;
        this.controllerPos = fallback.getPos();
        // GregTech removes the controller from its notifiable handlers inside the very method that is
        // being cancelled here, so remove only the leaving controller from notifiable handlers.
        this.appcompat$dropNotifiable(leaving);
        return !trackers.isEmpty();
    }

    /**
     * Removes the leaving controller from every {@link INotifiableHandler} field held by this part.
     * Uses the public {@link INotifiableHandler} interface directly so package-private handler
     * subclasses never fail with {@link IllegalAccessException} and unrelated fields are never touched.
     */
    @Unique
    private void appcompat$dropNotifiable(Object leaving) {
        if (!(leaving instanceof MetaTileEntity controller)) {
            return;
        }
        for (Class<?> type = this.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Object value;
                try {
                    field.setAccessible(true);
                    value = field.get(this);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    continue;
                }
                if (value instanceof INotifiableHandler handler) {
                    try {
                        handler.removeNotifiableMetaTileEntity(controller);
                    } catch (RuntimeException ignored) {
                        // Ignore custom handlers that reject removal.
                    }
                }
            }
        }
    }
}
