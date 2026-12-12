package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternWakePolicy;
import github.formlessdragon.appcompat.bridge.gtceu.PushGatePolicy;
import github.formlessdragon.appcompat.bridge.gtceu.RefundPolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refuses new orders while every controller behind this hatch is stopped or not formed.
 * <p>
 * A stopped multiblock kept accepting orders into its slots, which is how material ended up stranded
 * when the machine was switched off mid-order. The gate counts the hatch controller and the controller
 * of each bound mirror, and lets the push through as soon as one of them is formed and running; an
 * unattached part is not blocked because it has nowhere to push yet.
 * <p>
 * Readiness is queried reflectively: {@code isWorkingEnabled} comes from IControllable, while the
 * formation check is named differently across GregTech versions, and a controller that does not expose
 * it is treated as ready rather than blocking every order.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchPushGate {

    @Inject(method = "pushPattern", at = @At("HEAD"), cancellable = true)
    private void appcompat$refuseWhenEveryControllerIsStopped(
        appeng.api.networking.crafting.ICraftingPatternDetails pattern,
        net.minecraft.inventory.InventoryCrafting crafting,
        CallbackInfoReturnable<Boolean> cir) {
        int[] counts = this.appcompat$countControllers();
        if (!PushGatePolicy.allowsPush(counts[0], counts[1])) {
            cir.setReturnValue(false);
        }
    }

    /** @return {controllers seen, controllers that are formed and running} */
    /** True when that controller is formed and running, or hides the information. */
    private boolean appcompat$controllerReady(Object controller) {
        if (controller == null) {
            return false;
        }
        return this.appcompat$callBoolean(controller, "isWorkingEnabled")
            && this.appcompat$formationAllows(controller);
    }

    private int[] appcompat$countControllers() {
        int controllers = 0;
        int ready = 0;
        Object self = this;
        // Every controller the shared-part tracker knows about counts too, so a hatch that two
        // machines share is not refused while the other machine is still running.
        if (self instanceof github.formlessdragon.appcompat.bridge.gtceu.SharedControllerAccess access) {
            github.formlessdragon.appcompat.bridge.gtceu.SharedControllerTracker trackers =
                access.appcompat$trackers();
            if (trackers != null) {
                for (Object tracked : trackers.controllers()) {
                    controllers++;
                    if (this.appcompat$controllerReady(tracked)) {
                        ready++;
                    }
                }
            }
        }
        controllers += this.appcompat$hasController(self) ? 1 : 0;
        ready += this.appcompat$isReady(self) ? 1 : 0;
        try {
            Object mirrors = self.getClass().getMethod("getMirrors").invoke(self);
            if (mirrors instanceof java.util.List<?> list) {
                for (Object mirror : list) {
                    if (mirror == null) {
                        continue;
                    }
                    if (this.appcompat$hasController(mirror)) {
                        controllers++;
                    }
                    if (this.appcompat$isReady(mirror)) {
                        ready++;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // No mirror list: the hatch controller alone decides.
        }
        return new int[] { controllers, ready };
    }

    private boolean appcompat$hasController(Object part) {
        return this.appcompat$controllerOf(part) != null;
    }

    private Object appcompat$controllerOf(Object part) {
        if (part == null) {
            return null;
        }
        try {
            return part.getClass().getMethod("getController").invoke(part);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private boolean appcompat$isReady(Object part) {
        Object controller = this.appcompat$controllerOf(part);
        if (controller == null) {
            return false;
        }
        return this.appcompat$callBoolean(controller, "isWorkingEnabled")
            && this.appcompat$formationAllows(controller);
    }

    /** True when the controller reports itself formed, or does not expose that information at all. */
    private boolean appcompat$formationAllows(Object controller) {
        Boolean formed = this.appcompat$callBooleanOrNull(controller, "isFormed");
        if (formed == null) {
            formed = this.appcompat$callBooleanOrNull(controller, "isStructureFormed");
        }
        return formed == null || formed;
    }

    private boolean appcompat$callBoolean(Object target, String name) {
        Boolean value = this.appcompat$callBooleanOrNull(target, name);
        return value == null || value;
    }

    private Boolean appcompat$callBooleanOrNull(Object target, String name) {
        try {
            Object value = target.getClass().getMethod(name).invoke(target);
            return value instanceof Boolean flag ? flag : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }
}
