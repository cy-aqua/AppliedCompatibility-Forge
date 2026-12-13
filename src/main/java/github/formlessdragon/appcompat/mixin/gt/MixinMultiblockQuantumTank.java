package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessExportGuard;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessHatchBridge;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtechlite.gtlitecore.api.capability.handler.QuantumStorageHandler;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Adds O(T) full-tank early-stop to {@code MultiblockQuantumTank.exportFluids} and immediately
 * refreshes any attached {@code PartMachineQuantumAccessHatch} when soft-mallet working state toggles.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.multiblock.storage.MultiblockQuantumTank")
public abstract class MixinMultiblockQuantumTank {

    @Shadow(remap = false)
    private QuantumStorageHandler<FluidStack> storage;

    @Shadow(remap = false)
    private FluidTankList exportFluids;

    @Shadow(remap = false)
    private void markStorageDirty() {
    }

    @Inject(method = "exportFluids()V", at = @At("HEAD"), cancellable = true)
    private void appcompat$exportFluidsWithEarlyStop(final CallbackInfo ci) {
        if (QuantumAccessExportGuard.exportFluids(this.storage, this.exportFluids)) {
            this.markStorageDirty();
        }
        ci.cancel();
    }

    @Inject(method = "setWorkingEnabled(Z)V", at = @At("RETURN"))
    private void appcompat$refreshAccessHatchOnWorkingToggle(final boolean workingEnabled, final CallbackInfo ci) {
        final MultiblockControllerBase self = (MultiblockControllerBase) (Object) this;
        final World world = self.getWorld();
        if (world == null || world.isRemote || !self.isStructureFormed()) {
            return;
        }
        final List<IMultiblockPart> parts = self.getMultiblockParts();
        if (parts == null) {
            return;
        }
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i) instanceof QuantumAccessHatchBridge hatch) {
                hatch.appcompat$refreshOwnStorageProvider();
            }
        }
    }
}
