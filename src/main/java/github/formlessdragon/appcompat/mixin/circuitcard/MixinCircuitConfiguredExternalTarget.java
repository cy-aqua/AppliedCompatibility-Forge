package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.config.Actionable;
import ae2.api.config.PatternProviderInsertionMode;
import ae2.api.stacks.AEKey;
import ae2.helpers.patternprovider.PatternProviderTarget;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import gregtech.api.capability.IGhostSlotConfigurable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes BUG 2 on {@code CircuitConfiguredExternalTarget}: leaves {@code Actionable.SIMULATE} probes
 * side-effect free, backs up the old ghost circuit before the first {@code Actionable.MODULATE}
 * insertion, applies the target circuit strictly before inserting, and rolls back if the first
 * insertion returns {@code 0} or throws. Uses no synthetic instance fields because the target is a
 * Java {@code record}.
 */
@Pseudo
@Mixin(
    targets = "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails$CircuitConfiguredExternalTarget",
    remap = false
)
public abstract class MixinCircuitConfiguredExternalTarget {

    @Shadow(remap = false)
    private PatternProviderTarget delegate;

    @Shadow(remap = false)
    private IGhostSlotConfigurable ghostTarget;

    @Shadow(remap = false)
    private int circuitConfiguration;

    @Inject(
        method = "insert(Lae2/api/stacks/AEKey;JLae2/api/config/Actionable;Lae2/api/config/PatternProviderInsertionMode;)J",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$insertWithBackupAndRollback(final AEKey what, final long amount, final Actionable mode,
                                                       final PatternProviderInsertionMode insertionMode,
                                                       final CallbackInfoReturnable<Long> cir) {
        final long inserted = CircuitCardRuntimeGuard.insertExternalWithRollback(
            this, this.delegate, this.ghostTarget, this.circuitConfiguration, what, amount, mode, insertionMode
        );
        cir.setReturnValue(inserted);
    }
}
