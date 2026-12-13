package github.formlessdragon.appcompat.mixin.gt;

import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.IStorageChannel;
import github.formlessdragon.appcompat.bridge.gtceu.GtceuPatternHatchContainer;
import github.formlessdragon.appcompat.bridge.gtceu.PatternHatchSyncAccess;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityAEHostablePart;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.IWorldNameable;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Objects;

/**
 * Keeps {@link GtceuPatternHatchContainer} synchronized with direct hatch edits and live
 * {@code MetaTileEntityHolder} custom-name updates:
 * <ul>
 *     <li>Advances an O(1) version counter whenever {@code onPatternChange} runs so AE2's
 *     {@code VersionedInternalInventory} empty-slot cache never goes stale after MUI2 GUI edits.</li>
 *     <li>Synchronizes runtime {@code customName} changes from both terminal renames and Quartz
 *     Cutting Knife renames via GTCEu custom tile data because {@code MetaTileEntityHolder} only
 *     transmits {@code customName} during initial chunk sync ({@code writeInitialSyncData}).</li>
 * </ul>
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchSync
    extends MetaTileEntityAEHostablePart<IAEItemStack>
    implements PatternHatchSyncAccess {

    @Unique
    private long appcompat$patternInventoryVersion;

    @Unique
    private String appcompat$lastSyncedCustomName;

    @Unique
    private boolean appcompat$customNameSyncInitialized;

    protected MixinPatternInputHatchSync(ResourceLocation metaTileEntityId, int tier, boolean isExportHatch,
                                         Class<? extends IStorageChannel<IAEItemStack>> storageChannel) {
        super(metaTileEntityId, tier, isExportHatch, storageChannel);
    }

    @Override
    public long appcompat$getPatternInventoryVersion() {
        return this.appcompat$patternInventoryVersion;
    }

    @Override
    public void appcompat$syncCustomNameNow(@Nullable String customName) {
        String wireValue = customName == null ? "" : customName;
        this.appcompat$lastSyncedCustomName = wireValue;
        this.appcompat$customNameSyncInitialized = true;
        if (getWorld() != null && !getWorld().isRemote) {
            this.writeCustomData(
                GtceuPatternHatchContainer.CUSTOM_NAME_SYNC_ID,
                buf -> GtceuPatternHatchContainer.writeCustomNameSync(buf, wireValue)
            );
        }
    }

    @Inject(method = "onPatternChange", at = @At("HEAD"))
    private void appcompat$bumpPatternInventoryVersion(int slot, ItemStack stack, CallbackInfo ci) {
        this.appcompat$patternInventoryVersion++;
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void appcompat$syncHolderCustomNameChanges(CallbackInfo ci) {
        if (getWorld() == null || getWorld().isRemote) {
            return;
        }
        Object holder = getHolder();
        if (!(holder instanceof IWorldNameable nameable)) {
            return;
        }
        String current = nameable.hasCustomName() ? nameable.getName() : "";
        if (current == null) {
            current = "";
        }
        if (!this.appcompat$customNameSyncInitialized) {
            this.appcompat$lastSyncedCustomName = current;
            this.appcompat$customNameSyncInitialized = true;
            return;
        }
        if (!Objects.equals(this.appcompat$lastSyncedCustomName, current)) {
            this.appcompat$syncCustomNameNow(current);
        }
    }

    @Override
    public void receiveCustomData(int dataId, PacketBuffer buf) {
        if (dataId == GtceuPatternHatchContainer.CUSTOM_NAME_SYNC_ID) {
            GtceuPatternHatchContainer.applyCustomNameSync(getHolder(), buf);
            return;
        }
        super.receiveCustomData(dataId, buf);
    }
}
