package github.formlessdragon.appcompat.mixin.gt;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumHand;
import github.formlessdragon.appcompat.bridge.gtceu.PatternWakePolicy;
import github.formlessdragon.appcompat.bridge.gtceu.PushGatePolicy;
import github.formlessdragon.appcompat.bridge.gtceu.RefundPolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds a manual way to send stuck material back to the network.
 * <p>
 * The hatch refuses the click only for a sneak with an empty hand while a pattern slot still holds
 * material; the quartz knife rename needs a non-sneaking player and the interface and wrench paths
 * live outside this method, so neither is affected. The refund runs with {@code dropOnFail = false},
 * which leaves the material in the slot if the network is down instead of dropping it.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchRefund {

    @Inject(method = "onRightClick", at = @At("HEAD"), cancellable = true)
    private void appcompat$refundOnSneakRightClick(EntityPlayer player, EnumHand hand,
                                                   net.minecraft.util.EnumFacing facing,
                                                   codechicken.lib.raytracer.CuboidRayTraceResult hitResult,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if (player == null || player.getHeldItem(hand) == null || !player.getHeldItem(hand).isEmpty()) {
            return;
        }
        if (!RefundPolicy.shouldRefund(player.isSneaking(), true, this.appcompat$anySlotHoldsMaterial())) {
            return;
        }
        if (player.getEntityWorld() != null && player.getEntityWorld().isRemote) {
            cir.setReturnValue(true);
            return;
        }
        this.appcompat$refundAll(player);
        cir.setReturnValue(true);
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
                // A slot without those accessors holds no refund material for this purpose.
            }
        }
        return false;
    }

    private void appcompat$refundAll(EntityPlayer player) {
        Object[] slots = this.appcompat$slots();
        if (slots == null) {
            return;
        }
        Object proxy;
        try {
            proxy = this.getClass().getMethod("getProxy").invoke(this);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return;
        }
        Object source = new appeng.me.helpers.PlayerSource(player, null);
        for (Object slot : slots) {
            if (slot == null) {
                continue;
            }
            try {
                slot.getClass()
                    .getMethod("refund",
                        Class.forName("appeng.me.helpers.AENetworkProxy"),
                        Class.forName("appeng.api.networking.security.IActionSource"),
                        boolean.class)
                    .invoke(slot, proxy, source, false);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // A slot that cannot refund keeps its contents; nothing is dropped here by design.
            }
        }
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
