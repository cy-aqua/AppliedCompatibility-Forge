package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.crafting.IPatternDetails;
import ae2.api.implementations.blockentities.ICraftingMachine;
import ae2.api.stacks.KeyCounter;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardExecutionContext;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import gregtech.api.capability.IGhostSlotConfigurable;
import net.minecraft.util.EnumFacing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.OptionalInt;

/**
 * Fixes BUG 2 on {@code CircuitConfiguredCraftingMachine}: backs up the previous ghost circuit
 * before setting the target circuit, preserves strict "configure circuit first, then pushPattern"
 * ordering, and rolls back the old circuit if {@code delegate.pushPattern} returns {@code false}
 * or throws. Uses no synthetic instance fields because the target is a Java {@code record}.
 */
@Pseudo
@Mixin(
    targets = "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails$CircuitConfiguredCraftingMachine",
    remap = false
)
public abstract class MixinCircuitConfiguredCraftingMachine {

    @Shadow(remap = false)
    private IGhostSlotConfigurable ghostTarget;

    @Redirect(
        method = "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)Z",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/capability/IGhostSlotConfigurable;setGhostCircuitConfig(I)V"
        ),
        require = 1,
        remap = false
    )
    private void appcompat$backupAndSetCircuitBeforePush(final IGhostSlotConfigurable target, final int config) {
        final OptionalInt previous = CircuitCardRuntimeGuard.backupAndApplyGhostCircuit(target, config);
        CircuitCardExecutionContext.setPendingMachineBackup(previous);
    }

    @Redirect(
        method = "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)Z",
        at = @At(
            value = "INVOKE",
            target = "Lae2/api/implementations/blockentities/ICraftingMachine;pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)Z"
        ),
        require = 1,
        remap = false
    )
    private boolean appcompat$pushPatternWithRollback(final ICraftingMachine delegate,
                                                      final IPatternDetails pattern,
                                                      final KeyCounter[] inputs,
                                                      final int multiplier,
                                                      final EnumFacing direction) {
        final OptionalInt previous = CircuitCardExecutionContext.takePendingMachineBackup();
        return CircuitCardRuntimeGuard.invokePushPatternWithRollback(
            delegate, this.ghostTarget, previous, pattern, inputs, multiplier, direction
        );
    }
}
