package github.formlessdragon.appcompat.mixin.gt;

import ae2.helpers.IPriorityHost;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessPriorityHost;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables Supergiant's {@code PriorityTunerItem} to read, write, and batch-stage priorities on
 * {@code PartMachineQuantumAccessHatch} blocks hosted inside {@code MetaTileEntityHolder} without
 * matching unrelated GregTech machines.
 */
@Mixin(remap = false, targets = "ae2.items.tools.PriorityTunerItem")
public abstract class MixinPriorityTunerItem {

    @Inject(
        method = "findPriorityTarget(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/EnumFacing;)Lae2/items/tools/PriorityTunerItem$PriorityTarget;",
        at = @At("RETURN"),
        cancellable = true
    )
    private static void appcompat$resolveQuantumAccessTarget(final World world,
                                                             final BlockPos pos,
                                                             final Vec3d hit,
                                                             final EnumFacing side,
                                                             final CallbackInfoReturnable<Object> cir) {
        if (cir.getReturnValue() != null || world == null || pos == null) {
            return;
        }
        final IPriorityHost host = QuantumAccessPriorityHost.resolveFromTile(world.getTileEntity(pos));
        if (host == null) {
            return;
        }
        final Object target = QuantumAccessPriorityHost.createPriorityTarget(host);
        if (target != null) {
            cir.setReturnValue(target);
        }
    }

    @Inject(
        method = "findPriorityHost(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;I)Lae2/helpers/IPriorityHost;",
        at = @At("RETURN"),
        cancellable = true
    )
    private static void appcompat$resolveQuantumAccessHost(final World world,
                                                           final BlockPos pos,
                                                           final int side,
                                                           final CallbackInfoReturnable<IPriorityHost> cir) {
        if (cir.getReturnValue() != null || world == null || pos == null) {
            return;
        }
        final IPriorityHost host = QuantumAccessPriorityHost.resolveFromTile(world.getTileEntity(pos));
        if (host != null) {
            cir.setReturnValue(host);
        }
    }
}
