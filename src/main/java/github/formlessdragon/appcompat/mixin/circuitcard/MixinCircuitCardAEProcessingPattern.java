package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.crafting.pattern.AEProcessingPattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Raises {@link AEProcessingPattern}'s output slot validation cap to 32 (matching
 * {@code ae2gtaddon}'s {@code MixinAEProcessingPattern}) when {@code ae2gtaddon} is installed,
 * ensuring Extended Pattern Encoding Terminal patterns decode cleanly even when
 * {@code ae2gtaddon.mixins.json} was not loaded.
 */
@Mixin(value = AEProcessingPattern.class, priority = 1100, remap = false)
public abstract class MixinCircuitCardAEProcessingPattern {

    @ModifyArg(
        method = "<init>(Lae2/api/stacks/AEItemKey;)V",
        at = @At(
            value = "INVOKE",
            target = "Lae2/crafting/pattern/AEProcessingPattern;validateSparseStacks(Ljava/util/List;ILjava/lang/String;)V",
            ordinal = 1
        ),
        index = 1,
        require = 1,
        remap = false
    )
    private static int appcompat$allowThirtyTwoOutputs(final int maxOutputSlots) {
        return Math.max(maxOutputSlots, 32);
    }
}
