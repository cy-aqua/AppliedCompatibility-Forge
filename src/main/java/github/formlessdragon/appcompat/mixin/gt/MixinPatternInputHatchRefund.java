package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternHatchActions;
import github.formlessdragon.appcompat.bridge.gtceu.PatternSlotInspector;
import github.formlessdragon.appcompat.bridge.gtceu.RefundPolicy;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds a manual way to send stuck material back to the network.
 * <p>
 * The hatch intercepts the click only for a sneak with an empty hand while a pattern slot still holds
 * material; the quartz knife rename needs a non-sneaking player and the interface and wrench paths
 * live outside this method, so neither is affected. The refund delegates to
 * {@link PatternHatchActions#refundAllToMe(Object, EntityPlayer)} which runs with
 * {@code dropOnFail = false}, leaving the material in the slot if the network is down instead of
 * dropping it.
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
        PatternHatchActions.refundAllToMe(this, player);
        cir.setReturnValue(true);
    }
}
