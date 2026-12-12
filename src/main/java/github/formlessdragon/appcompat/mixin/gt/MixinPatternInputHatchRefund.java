package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternSlotInspector;
import github.formlessdragon.appcompat.bridge.gtceu.RefundPolicy;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds a manual way to send stuck material back to the network.
 * <p>
 * The hatch intercepts the click only for a sneak with an empty hand while a pattern slot still holds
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
        if (!RefundPolicy.shouldRefund(player.isSneaking(), true, PatternSlotInspector.anySlotHoldsMaterial(this))) {
            return;
        }
        if (player.getEntityWorld() != null && player.getEntityWorld().isRemote) {
            cir.setReturnValue(true);
            return;
        }
        this.appcompat$refundAll(player);
        cir.setReturnValue(true);
    }

    @Unique
    private void appcompat$refundAll(EntityPlayer player) {
        Object[] slots = PatternSlotInspector.slotsOf(this);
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
}
