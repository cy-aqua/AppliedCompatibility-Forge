package github.formlessdragon.appcompat.mixin.gt;

import gregtechlite.gtlitecore.common.metatileentity.part.PartMachineQuantumAccessHatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates the redundant {@code notifyME()} call inside
 * {@code PartMachineQuantumAccessHatch$QuantumStorageFluidHandler.extractItems}.
 * <p>
 * Extracting fluid already notifies listeners through {@code QuantumStorageHandler.extract} and
 * {@code QuantumAccessStorageAdapter}; posting {@code MENetworkCellArrayUpdate} on every single
 * extraction caused a full unmount/remount cycle while {@code NetworkStorage} held
 * {@code mountsInUse = true}.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineQuantumAccessHatch$QuantumStorageFluidHandler")
public abstract class MixinQuantumStorageFluidHandler {

    @Redirect(
        method = "extractItems(Lappeng/api/storage/data/IAEFluidStack;Lappeng/api/config/Actionable;Lappeng/api/networking/security/IActionSource;)Lappeng/api/storage/data/IAEFluidStack;",
        at = @At(
            value = "INVOKE",
            target = "Lgregtechlite/gtlitecore/common/metatileentity/part/PartMachineQuantumAccessHatch;notifyME()V"
        ),
        remap = false
    )
    private void appcompat$suppressFluidExtractRemount(final PartMachineQuantumAccessHatch hatch) {
        // Intentional no-op: incremental delta listeners already propagate the extraction.
    }
}
