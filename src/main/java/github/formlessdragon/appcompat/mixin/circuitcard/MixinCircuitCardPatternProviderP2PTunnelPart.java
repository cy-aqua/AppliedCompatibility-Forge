package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.implementations.blockentities.ICraftingMachine;
import ae2.api.networking.security.IActionSource;
import ae2.helpers.patternprovider.PatternProviderTarget;
import ae2.parts.p2p.PatternProviderP2PTunnelPart;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardExecutionContext;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import gregtech.api.capability.IGhostSlotConfigurable;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Extends ghost-circuit configuration (both {@code 0..32} and no-circuit reset
 * {@code GhostCircuitItemStackHandler.NO_CONFIG = -1}) through Pattern Provider P2P tunnels
 * (1-to-many and many-to-many) at {@code RETURN} without conflicting with {@code ae2gtaddon}.
 */
@Mixin(value = PatternProviderP2PTunnelPart.class, priority = 1100, remap = false)
public abstract class MixinCircuitCardPatternProviderP2PTunnelPart {

    @Inject(
        method = "findRemoteMachineTarget()Lae2/parts/p2p/PatternProviderP2PTunnelPart$RemoteMachineTarget;",
        at = @At("RETURN"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$wrapRemoteMachineCircuitTarget(
        final CallbackInfoReturnable<PatternProviderP2PTunnelPart.RemoteMachineTarget> cir) {
        final PatternProviderP2PTunnelPart.RemoteMachineTarget result = cir.getReturnValue();
        if (result == null
            || !CircuitCardExecutionContext.isCircuitControlActive()
            || CircuitCardRuntimeGuard.isAlreadyCircuitWrappedMachine(result.machine())) {
            return;
        }
        final TileEntity adjacent = appcompat$findAdjacentTargetTile();
        final IGhostSlotConfigurable ghost = CircuitCardRuntimeGuard.findGhostCircuitTarget(adjacent, result.machine());
        if (ghost != null) {
            final ICraftingMachine wrapped = CircuitCardRuntimeGuard.wrapConfiguredCraftingMachine(
                result.machine(), ghost, CircuitCardExecutionContext.getDesiredCircuitConfig()
            );
            cir.setReturnValue(new PatternProviderP2PTunnelPart.RemoteMachineTarget(
                wrapped, result.batchTarget(), result.ejectionDirection()
            ));
        }
    }

    @Inject(
        method = "findRemoteExternalTarget(Lae2/api/networking/security/IActionSource;)Lae2/helpers/patternprovider/PatternProviderTarget;",
        at = @At("RETURN"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$wrapRemoteExternalCircuitTarget(final IActionSource actionSource,
                                                           final CallbackInfoReturnable<PatternProviderTarget> cir) {
        final PatternProviderTarget result = cir.getReturnValue();
        if (result == null
            || !CircuitCardExecutionContext.isCircuitControlActive()
            || CircuitCardRuntimeGuard.isAlreadyCircuitWrappedExternal(result)) {
            return;
        }
        final TileEntity adjacent = appcompat$findAdjacentTargetTile();
        final IGhostSlotConfigurable ghost = CircuitCardRuntimeGuard.findGhostCircuitTarget(adjacent, null);
        if (ghost != null) {
            cir.setReturnValue(CircuitCardRuntimeGuard.wrapConfiguredExternalTarget(
                result, ghost, CircuitCardExecutionContext.getDesiredCircuitConfig()
            ));
        }
    }

    @Unique
    @Nullable
    private TileEntity appcompat$findAdjacentTargetTile() {
        final PatternProviderP2PTunnelPart self = (PatternProviderP2PTunnelPart) (Object) this;
        final EnumFacing side = self.getSide();
        final TileEntity hostTile = self.getTileEntity();
        if (side == null || hostTile == null) {
            return null;
        }
        final World world = hostTile.getWorld();
        if (world == null) {
            return null;
        }
        final BlockPos targetPos = hostTile.getPos().offset(side);
        return world.isBlockLoaded(targetPos) ? world.getTileEntity(targetPos) : null;
    }
}
