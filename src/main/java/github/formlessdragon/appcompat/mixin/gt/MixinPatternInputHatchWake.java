package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternWakePolicy;
import github.formlessdragon.appcompat.bridge.gtceu.PushGatePolicy;
import github.formlessdragon.appcompat.bridge.gtceu.RefundPolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the GTLite pattern input hatch awake while a pattern slot still holds material.
 * <p>
 * {@code shouldUpdate()} clears {@code justHadNewItems} when it reads it, so a push that could not go
 * through (output full, machine without power, another order still queued) left the material in the
 * slot with nothing left to trigger a rescan and the machine sat idle until the player touched it.
 * The method still clears the flag on its own path; only a false answer with a non-empty slot is turned
 * back into true, and an empty hatch keeps answering false so nothing rescans without work.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchWake {

    @Inject(method = "shouldUpdate", at = @At("RETURN"), cancellable = true)
    private void appcompat$keepAwakeWhileSlotsHoldMaterial(CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        if (PatternWakePolicy.shouldWake(false, this.appcompat$anySlotHoldsMaterial())) {
            cir.setReturnValue(true);
        }
    }

    private boolean appcompat$anySlotHoldsMaterial() {
        Object[] slots = this.appcompat$slots();
        if (slots == null) {
            return false;
        }
        for (Object slot : slots) {
            if (slot == null) {
                continue;
            }
            try {
                Object items = slot.getClass().getMethod("getItemInventory").invoke(slot);
                if (items instanceof java.util.List<?> list && !list.isEmpty()) {
                    return true;
                }
                Object fluids = slot.getClass().getMethod("getFluidInventory").invoke(slot);
                if (fluids instanceof java.util.List<?> list && !list.isEmpty()) {
                    return true;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // A slot without those accessors cannot hold refund material for this purpose.
            }
        }
        return false;
    }
/** @return the pattern slots of the target, read reflectively so no field type has to match. */
    private Object[] appcompat$slots() {
        for (Class<?> type = this.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField("internalInventory");
                field.setAccessible(true);
                Object value = field.get(this);
                return value instanceof Object[] slots ? slots : null;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep looking in the superclass.
            }
        }
        return null;
    }
}
