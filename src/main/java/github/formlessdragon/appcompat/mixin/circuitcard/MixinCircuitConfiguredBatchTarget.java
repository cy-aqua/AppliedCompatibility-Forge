package github.formlessdragon.appcompat.mixin.circuitcard;

import gregtech.api.capability.IGhostSlotConfigurable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes BUG 1 in {@code ae2gtaddon}: {@code CircuitConfiguredBatchTarget.getMaxPatternPushMultiplier}
 * is a pure probe call and must not mutate the machine's ghost circuit before a real push commits.
 */
@Pseudo
@Mixin(
    targets = "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails$CircuitConfiguredBatchTarget",
    remap = false
)
public abstract class MixinCircuitConfiguredBatchTarget {

    @Redirect(
        method = "getMaxPatternPushMultiplier(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)I",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/capability/IGhostSlotConfigurable;setGhostCircuitConfig(I)V"
        ),
        require = 1,
        remap = false
    )
    private void appcompat$suppressGhostCircuitMutationDuringProbe(final IGhostSlotConfigurable ghostTarget,
                                                                   final int circuitConfiguration) {
        // Intentional no-op: probing batch push multiplier must have zero side effects.
    }
}
