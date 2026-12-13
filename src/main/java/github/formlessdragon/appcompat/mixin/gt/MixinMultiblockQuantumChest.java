package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessExportGuard;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessHatchBridge;
import gregtech.api.capability.impl.ItemHandlerList;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtechlite.gtlitecore.api.capability.handler.QuantumStorageHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Adds O(S) full-bus early-stop to {@code MultiblockQuantumChest.exportItems} and immediately
 * refreshes any attached {@code PartMachineQuantumAccessHatch} when soft-mallet working state toggles.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.multiblock.storage.MultiblockQuantumChest")
public abstract class MixinMultiblockQuantumChest {

    @Shadow(remap = false)
    private QuantumStorageHandler<ItemStack> storage;

    @Shadow(remap = false)
    private ItemHandlerList exportItems;

    @Shadow(remap = false)
    private void markStorageDirty() {
    }

    @Inject(method = "exportItems()V", at = @At("HEAD"), cancellable = true)
    private void appcompat$exportItemsWithEarlyStop(final CallbackInfo ci) {
        if (QuantumAccessExportGuard.exportItems(this.storage, this.exportItems)) {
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
