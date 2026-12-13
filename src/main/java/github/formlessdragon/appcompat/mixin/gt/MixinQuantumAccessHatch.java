package github.formlessdragon.appcompat.mixin.gt;

import ae2.api.networking.IGrid;
import ae2.api.networking.IGridNode;
import ae2.api.networking.storage.IStorageService;
import ae2.api.stacks.AEFluidKey;
import ae2.api.stacks.AEItemKey;
import appeng.api.config.AccessRestriction;
import appeng.me.helpers.AENetworkProxy;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessHatchBridge;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessHatchUiBuilder;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumAccessStorageAdapter;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiblockPart;
import gregtechlite.gtlitecore.common.metatileentity.multiblock.storage.MultiblockQuantumChest;
import gregtechlite.gtlitecore.common.metatileentity.multiblock.storage.MultiblockQuantumTank;
import gregtechlite.gtlitecore.common.metatileentity.part.PartMachineQuantumAccessHatch;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.math.BigInteger;

/**
 * Enhances GTLiteCore's {@link PartMachineQuantumAccessHatch}:
 * <ul>
 *     <li>Phase 1: Adds AccessRestriction, Sticky, and Status UI controls; fixes missing
 *     {@code readMode} NBT key defaulting to {@code NO_ACCESS}.</li>
 *     <li>Phase 2: Routes AE and external GT mutations through O(1) {@link QuantumAccessStorageAdapter}
 *     deltas (preserving Fluid NBT), suppresses reentrant full-cache invalidations, and targets
 *     {@code notifyME()} to refresh only this hatch's own storage provider node.</li>
 * </ul>
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineQuantumAccessHatch")
public abstract class MixinQuantumAccessHatch implements QuantumAccessHatchBridge {

    @Shadow(remap = false)
    private int _priority;

    @Shadow(remap = false)
    private AccessRestriction readMode;

    @Shadow(remap = false)
    private boolean sticky;

    @Shadow(remap = false)
    private boolean lastActive;

    @Shadow(remap = false)
    private void setPriority(int priority) {
    }

    @Shadow(remap = false)
    private void setReadMode(int mode) {
    }

    @Shadow(remap = false)
    public abstract AENetworkProxy getProxy();

    @Shadow(remap = false)
    public abstract void notifyME();

    @Unique
    private QuantumAccessStorageAdapter appcompat$fastAdapter;

    @Unique
    private boolean appcompat$inAdapterMutation;

    @Unique
    private static volatile Object appcompat$kotlinUnit;

    @Unique
    private static Object appcompat$kotlinUnitInstance() {
        Object cached = appcompat$kotlinUnit;
        if (cached != null) {
            return cached;
        }
        try {
            cached = Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
            appcompat$kotlinUnit = cached;
            return cached;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @Override
    public int appcompat$getPriority() {
        return this._priority;
    }

    @Override
    public void appcompat$setPriority(final int priority) {
        this.setPriority(priority);
    }

    @Override
    public AccessRestriction appcompat$getReadMode() {
        return this.readMode == null ? AccessRestriction.READ_WRITE : this.readMode;
    }

    @Override
    public void appcompat$setReadModeOrdinal(final int ordinal) {
        final AccessRestriction[] values = AccessRestriction.values();
        final int safeOrdinal = ordinal >= 0 && ordinal < values.length
            ? ordinal
            : AccessRestriction.READ_WRITE.ordinal();
        this.setReadMode(safeOrdinal);
    }

    @Override
    public boolean appcompat$isSticky() {
        return this.sticky;
    }

    @Override
    public void appcompat$setSticky(final boolean sticky) {
        if (this.sticky == sticky) {
            return;
        }
        this.sticky = sticky;
        final MetaTileEntityMultiblockPart self = (MetaTileEntityMultiblockPart) (Object) this;
        final World world = self.getWorld();
        if (world != null && !world.isRemote) {
            this.notifyME();
            self.markDirty();
        }
    }

    @Override
    public boolean appcompat$isMeOnline() {
        final MetaTileEntityMultiblockPart self = (MetaTileEntityMultiblockPart) (Object) this;
        final World world = self.getWorld();
        if (world != null && world.isRemote) {
            return this.lastActive;
        }
        final AENetworkProxy proxy = this.getProxy();
        return proxy != null && proxy.isActive() && proxy.isPowered();
    }

    @Override
    public int appcompat$getControllerKind() {
        final MultiblockControllerBase controller = ((MetaTileEntityMultiblockPart) (Object) this).getController();
        if (controller instanceof MultiblockQuantumChest) {
            return CONTROLLER_ITEM_ARRAY;
        }
        if (controller instanceof MultiblockQuantumTank) {
            return CONTROLLER_FLUID_ARRAY;
        }
        return CONTROLLER_NONE;
    }

    @Override
    public boolean appcompat$isControllerWorkingEnabled() {
        final MultiblockControllerBase controller = ((MetaTileEntityMultiblockPart) (Object) this).getController();
        if (controller instanceof MultiblockQuantumChest chest) {
            return chest.isWorkingEnabled();
        }
        if (controller instanceof MultiblockQuantumTank tank) {
            return tank.isWorkingEnabled();
        }
        return false;
    }

    @Override
    public Object appcompat$getController() {
        return ((MetaTileEntityMultiblockPart) (Object) this).getController();
    }

    @Override
    public boolean appcompat$refreshOwnStorageProvider() {
        final AENetworkProxy proxy = this.getProxy();
        if (proxy == null || proxy.getManagedHost() == null) {
            return false;
        }
        final IGridNode node = proxy.getManagedHost().node().getNode();
        final IGrid grid = proxy.getManagedHost().node().getGrid();
        if (node == null || grid == null) {
            return false;
        }
        final IStorageService storageService = grid.getStorageService();
        if (storageService == null) {
            return false;
        }
        try {
            storageService.refreshNodeStorageProvider(node);
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    @Override
    public void appcompat$bindFastAdapter(final QuantumAccessStorageAdapter adapter) {
        this.appcompat$fastAdapter = adapter;
    }

    @Override
    public QuantumAccessStorageAdapter appcompat$getFastAdapter() {
        return this.appcompat$fastAdapter;
    }

    @Override
    public boolean appcompat$isInAdapterMutation() {
        return this.appcompat$inAdapterMutation;
    }

    @Override
    public void appcompat$setInAdapterMutation(final boolean active) {
        this.appcompat$inAdapterMutation = active;
    }

    @Inject(method = "buildUI(Lcom/cleanroommc/modularui/factory/PosGuiData;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;Lcom/cleanroommc/modularui/screen/UISettings;)Lcom/cleanroommc/modularui/screen/ModularPanel;",
        at = @At("RETURN"))
    private void appcompat$addAccessAndStickyControls(final PosGuiData guiData,
                                                      final PanelSyncManager syncManager,
                                                      final UISettings settings,
                                                      final CallbackInfoReturnable<ModularPanel> cir) {
        QuantumAccessHatchUiBuilder.enhancePanel(this, cir.getReturnValue(), syncManager);
    }

    @Inject(method = "readFromNBT(Lnet/minecraft/nbt/NBTTagCompound;)V", at = @At("HEAD"))
    private void appcompat$sanitizeReadModeOrdinal(final NBTTagCompound data, final CallbackInfo ci) {
        QuantumAccessHatchUiBuilder.sanitizeReadModeTag(data);
    }

    @Inject(method = "readFromNBT(Lnet/minecraft/nbt/NBTTagCompound;)V", at = @At("RETURN"))
    private void appcompat$defaultMissingReadMode(final NBTTagCompound data, final CallbackInfo ci) {
        this.readMode = QuantumAccessHatchUiBuilder.resolveReadModeAfterLoad(data, this.readMode);
    }

    @Inject(method = "notifyME()V", at = @At("HEAD"), cancellable = true)
    private void appcompat$targetedNotifyMe(final CallbackInfo ci) {
        if (this.appcompat$inAdapterMutation) {
            ci.cancel();
            return;
        }
        if (this.appcompat$refreshOwnStorageProvider()) {
            ci.cancel();
        }
    }

    @Inject(method = "itemAlteration$lambda$3(Lgregtechlite/gtlitecore/common/metatileentity/part/PartMachineQuantumAccessHatch;Lnet/minecraft/item/ItemStack;Ljava/math/BigInteger;)Lkotlin/Unit;",
        at = @At("HEAD"), cancellable = true)
    private static void appcompat$incrementalItemAlteration(final PartMachineQuantumAccessHatch self,
                                                            final ItemStack stack,
                                                            final BigInteger delta,
                                                            final CallbackInfoReturnable<Object> cir) {
        if (!((Object) self instanceof QuantumAccessHatchBridge bridge)) {
            return;
        }
        if (bridge.appcompat$isInAdapterMutation()) {
            cir.setReturnValue(appcompat$kotlinUnitInstance());
            return;
        }
        final QuantumAccessStorageAdapter adapter = bridge.appcompat$getFastAdapter();
        if (adapter != null) {
            final AEItemKey key = AEItemKey.of(stack);
            if (key != null) {
                adapter.onExternalChange(key, delta);
            }
            cir.setReturnValue(appcompat$kotlinUnitInstance());
        }
    }

    @Inject(method = "fluidAlteration$lambda$5(Lgregtechlite/gtlitecore/common/metatileentity/part/PartMachineQuantumAccessHatch;Lnet/minecraftforge/fluids/FluidStack;Ljava/math/BigInteger;)Lkotlin/Unit;",
        at = @At("HEAD"), cancellable = true)
    private static void appcompat$incrementalFluidAlteration(final PartMachineQuantumAccessHatch self,
                                                             final FluidStack stack,
                                                             final BigInteger delta,
                                                             final CallbackInfoReturnable<Object> cir) {
        if (!((Object) self instanceof QuantumAccessHatchBridge bridge)) {
            return;
        }
        if (bridge.appcompat$isInAdapterMutation()) {
            cir.setReturnValue(appcompat$kotlinUnitInstance());
            return;
        }
        final QuantumAccessStorageAdapter adapter = bridge.appcompat$getFastAdapter();
        if (adapter != null) {
            // AEFluidKey.of(stack) preserves FluidStack.tag (fixing gtlitecore's tag-dropping copy).
            final AEFluidKey key = AEFluidKey.of(stack);
            if (key != null) {
                adapter.onExternalChange(key, delta);
            }
            cir.setReturnValue(appcompat$kotlinUnitInstance());
        }
    }
}
