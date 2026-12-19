package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.client.PatternRecipeTransferEvent;
import github.formlessdragon.appcompat.bridge.circuitcard.client.CircuitCardHeiTransferClientBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures the standard Pattern Encoding Terminal's green/red circuit toggle controls HEI recipe
 * transfer even when {@code ae2gtaddon.mixins.json} was not loaded by Forge/MixinBooter (or in a
 * split-brain state where {@code MixinProcessingEncodingPanel} was not applied).
 * <p>
 * Must inject at {@code @At("RETURN")} rather than {@code @At("TAIL")}: when
 * {@code ContainerPatternEncodingTerm} does not implement {@code ProcessingPatternCircuitImportMode}
 * (or its field stays {@code false}), {@code HeiPatternInputFilterHandler#onPatternRecipeTransfer}
 * exits via an early {@code return} for every non-Assembly-Line recipe, bypassing {@code @At("TAIL")}.
 */
@Pseudo
@Mixin(targets = "com.formlessDragon.ae2gtaddon.client.handler.HeiPatternInputFilterHandler", remap = false)
public abstract class MixinCircuitCardHeiPatternInputFilterHandler {

    @Inject(
        method = "onPatternRecipeTransfer(Lae2/api/client/PatternRecipeTransferEvent;)V",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$applyStandardTerminalCircuitToggle(final PatternRecipeTransferEvent event,
                                                              final CallbackInfo ci) {
        CircuitCardHeiTransferClientBridge.filterStandardTerminalHeiTransferIfNeeded(event);
    }
}
