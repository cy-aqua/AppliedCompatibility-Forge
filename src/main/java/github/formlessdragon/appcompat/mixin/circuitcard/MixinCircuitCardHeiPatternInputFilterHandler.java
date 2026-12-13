package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.client.PatternRecipeTransferEvent;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardAbiBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures the standard Pattern Encoding Terminal's green/red circuit toggle controls HEI recipe
 * transfer even when {@code ae2gtaddon.mixins.json} was not loaded by Forge/MixinBooter.
 */
@Pseudo
@Mixin(targets = "com.formlessDragon.ae2gtaddon.client.handler.HeiPatternInputFilterHandler", remap = false)
public abstract class MixinCircuitCardHeiPatternInputFilterHandler {

    @Inject(
        method = "onPatternRecipeTransfer(Lae2/api/client/PatternRecipeTransferEvent;)V",
        at = @At("TAIL"),
        require = 1,
        remap = false
    )
    private void appcompat$applyStandardTerminalCircuitToggle(final PatternRecipeTransferEvent event,
                                                              final CallbackInfo ci) {
        CircuitCardAbiBridge.filterStandardTerminalHeiTransferIfNeeded(event);
    }
}
