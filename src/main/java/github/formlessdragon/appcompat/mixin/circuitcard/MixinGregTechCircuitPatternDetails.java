package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.crafting.IPatternDetails;
import ae2.api.stacks.KeyCounter;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardAbiBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates {@link ClassCastException} inside {@code GregTechCircuitPatternDetails} where
 * {@code ae2gtaddon} casts {@link KeyCounter#iterator()} entries to unrelocated
 * {@code it.unimi.dsi.fastutil.objects.Object2LongMap$Entry} instead of Supergiant's relocated
 * {@code ae2.shadow.fastutil.objects.Object2LongMap$Entry}.
 */
@Pseudo
@Mixin(targets = "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails", remap = false)
public abstract class MixinGregTechCircuitPatternDetails {

    @Inject(
        method = "filterInputHolder([Lae2/api/stacks/KeyCounter;)[Lae2/api/stacks/KeyCounter;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$safeFilterInputHolder(final KeyCounter[] inputHolder,
                                                        final CallbackInfoReturnable<KeyCounter[]> cir) {
        cir.setReturnValue(CircuitCardAbiBridge.filterInputHolder(inputHolder));
    }

    @Inject(
        method = "filterInputCounter(Lae2/api/stacks/KeyCounter;)Lae2/api/stacks/KeyCounter;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$safeFilterInputCounter(final KeyCounter input,
                                                         final CallbackInfoReturnable<KeyCounter> cir) {
        cir.setReturnValue(CircuitCardAbiBridge.filterInputCounter(input));
    }

    @Inject(
        method = "getInputPushMultiplier([Lae2/api/stacks/KeyCounter;[Lae2/api/crafting/IPatternDetails$IInput;)J",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$safeGetInputPushMultiplier(final KeyCounter[] inputHolder,
                                                             final IPatternDetails.IInput[] inputs,
                                                             final CallbackInfoReturnable<Long> cir) {
        cir.setReturnValue(CircuitCardAbiBridge.getInputPushMultiplier(inputHolder, inputs));
    }
}
