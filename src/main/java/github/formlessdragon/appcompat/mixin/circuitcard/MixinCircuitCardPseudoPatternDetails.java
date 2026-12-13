package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.crafting.IPatternDetails;
import ae2.helpers.patternprovider.PseudoPatternDetails;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ensures {@link PseudoPatternDetails#isPseudo(IPatternDetails)} and
 * {@link PseudoPatternDetails#unwrap(IPatternDetails)} transparently unwrap
 * {@code GregTechCircuitPatternDetails} wrappers even when {@code ae2gtaddon.mixins.json} was not
 * queued by Forge/MixinBooter.
 */
@Mixin(value = PseudoPatternDetails.class, priority = 1100, remap = false)
public abstract class MixinCircuitCardPseudoPatternDetails {

    @Inject(
        method = "isPseudo(Lae2/api/crafting/IPatternDetails;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$isFilteredPseudo(final IPatternDetails details,
                                                   final CallbackInfoReturnable<Boolean> cir) {
        if (CircuitCardRuntimeGuard.isFilteredCircuitPattern(details)) {
            final IPatternDetails unwrapped = CircuitCardRuntimeGuard.unwrapCircuitPattern(details);
            if (unwrapped != details) {
                cir.setReturnValue(PseudoPatternDetails.isPseudo(unwrapped));
            }
        }
    }

    @Inject(
        method = "unwrap(Lae2/api/crafting/IPatternDetails;)Lae2/api/crafting/IPatternDetails;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$unwrapFilteredPseudo(final IPatternDetails details,
                                                       final CallbackInfoReturnable<IPatternDetails> cir) {
        if (CircuitCardRuntimeGuard.isFilteredCircuitPattern(details)) {
            final IPatternDetails unwrapped = CircuitCardRuntimeGuard.unwrapCircuitPattern(details);
            if (unwrapped != details) {
                final IPatternDetails pseudoUnwrapped = PseudoPatternDetails.unwrap(unwrapped);
                cir.setReturnValue(CircuitCardRuntimeGuard.unwrapCircuitPattern(pseudoUnwrapped));
            }
        }
    }
}
