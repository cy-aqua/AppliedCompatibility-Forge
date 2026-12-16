package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.api.widget.IGuiAction;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.slot.IOnSlotChanged;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.RecipeLogicBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.RecipeMemoryBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.WorkbenchBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchHelper;
import gregtech.api.capability.impl.ItemHandlerList;
import gregtech.common.inventory.handlers.SingleItemStackHandler;
import gregtech.common.inventory.handlers.ToolItemStackHandler;
import gregtech.common.metatileentities.storage.CraftingRecipeLogic;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import gregtech.common.metatileentities.storage.MetaTileEntityWorkbench;
import gregtech.common.mui.widget.workbench.CraftingInputSlot;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Fixes GregTech #2901 {@link MetaTileEntityWorkbench} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>C4:</b> Allocates per-open session {@link CraftingRecipeLogic} and
 *     {@link CraftingRecipeMemory} instances in {@code buildUI} backed by the tile's canonical
 *     grid/inventories/memory so multiple concurrent players never overwrite or dispose each
 *     other's {@code SyncHandler}s.</li>
 *     <li><b>C7:</b> Removes the server-only non-empty-first {@code List.sort} in
 *     {@code createInventoryPage} so server and client register {@code connected_inventory} slots
 *     in identical deterministic order.</li>
 *     <li><b>C8:</b> Configures {@code settings.canInteractWith} with validity, dimension,
 *     chunk-loaded, and 8-block distance checks.</li>
 *     <li><b>C9 &amp; H3:</b> Hardens {@code computeConnectedInventory} with {@code isBlockLoaded},
 *     {@code !isInvalid()}, and identity deduplication; refreshes handlers on {@code buildUI} and
 *     disables stale inventory-page slots after neighbor topology changes.</li>
 *     <li><b>H1:</b> Marks the workbench dirty on {@code craftingGrid}, {@code toolInventory},
 *     {@code recipeMemory}, and {@code itemsCrafted} changes.</li>
 *     <li><b>L1:</b> Guards {@code writeCustomData} in {@code getCraftingRecipeLogic} to server
 *     side only.</li>
 * </ul>
 */
@Mixin(value = MetaTileEntityWorkbench.class, remap = false)
public abstract class MixinMetaTileEntityWorkbench implements WorkbenchBridge {

    @Shadow
    @Final
    private ItemStackHandler craftingGrid;

    @Shadow
    @Final
    private ItemStackHandler toolInventory;

    @Shadow
    private ItemHandlerList connectedInventory;

    @Shadow
    @Final
    @Mutable
    private CraftingRecipeMemory recipeMemory;

    @Shadow
    private CraftingRecipeLogic recipeLogic;

    @Shadow
    public abstract IItemHandlerModifiable getAvailableHandlers();

    @Unique
    private int appcompat$neighborRevision;

    @Unique
    private CraftingRecipeLogic appcompat$savedTileLogic;

    @Unique
    private CraftingRecipeMemory appcompat$savedTileMemory;

    @Unique
    private CraftingRecipeLogic appcompat$activeBuildLogic;

    @Unique
    private CraftingRecipeMemory appcompat$activeBuildMemory;

    @Override
    public void appcompat$markWorkbenchDirty() {
        final MetaTileEntityWorkbench self = (MetaTileEntityWorkbench) (Object) this;
        self.markDirty();
    }

    @Override
    public int appcompat$getNeighborRevision() {
        return this.appcompat$neighborRevision;
    }

    @Override
    public IItemHandlerModifiable appcompat$getLiveAvailableHandlers() {
        return this.getAvailableHandlers();
    }

    @Override
    public Object appcompat$getActiveBuildLogic() {
        return this.appcompat$activeBuildLogic;
    }

    @Override
    public Object appcompat$getActiveBuildMemory() {
        return this.appcompat$activeBuildMemory;
    }

    // H1: Ensure craftingGrid marks workbench dirty on every change.
    @Redirect(
        method = "<init>(Lnet/minecraft/util/ResourceLocation;)V",
        at = @At(
            value = "NEW",
            target = "(I)Lgregtech/common/inventory/handlers/SingleItemStackHandler;"
        ),
        require = 1
    )
    private SingleItemStackHandler appcompat$createDirtyMarkingCraftingGrid(final int size) {
        final WorkbenchBridge bridge = this;
        return new SingleItemStackHandler(size) {
            @Override
            protected void onContentsChanged(final int slot) {
                super.onContentsChanged(slot);
                bridge.appcompat$markWorkbenchDirty();
            }
        };
    }

    // H1: Ensure toolInventory marks workbench dirty on every change.
    @Redirect(
        method = "<init>(Lnet/minecraft/util/ResourceLocation;)V",
        at = @At(
            value = "NEW",
            target = "(I)Lgregtech/common/inventory/handlers/ToolItemStackHandler;"
        ),
        require = 1
    )
    private ToolItemStackHandler appcompat$createDirtyMarkingToolInventory(final int size) {
        final WorkbenchBridge bridge = this;
        return new ToolItemStackHandler(size) {
            @Override
            protected void onContentsChanged(final int slot) {
                super.onContentsChanged(slot);
                bridge.appcompat$markWorkbenchDirty();
            }
        };
    }

    // H1: Bind canonical recipeMemory to this workbench for markDirty().
    @Inject(
        method = "<init>(Lnet/minecraft/util/ResourceLocation;)V",
        at = @At("RETURN"),
        require = 1
    )
    private void appcompat$bindCanonicalMemory(final ResourceLocation id, final CallbackInfo ci) {
        if ((Object) this.recipeMemory instanceof RecipeMemoryBridge memoryBridge) {
            memoryBridge.appcompat$bindBacking(null, this);
        }
    }

    // H1: Mark dirty when itemsCrafted updates.
    @Inject(method = "setItemsCrafted(I)V", at = @At("TAIL"), require = 1)
    private void appcompat$markDirtyOnItemsCrafted(final int itemsCrafted, final CallbackInfo ci) {
        this.appcompat$markWorkbenchDirty();
    }

    // H3: Increment neighbor revision so all open session logics refresh availableHandlers.
    @Inject(method = "onNeighborChanged()V", at = @At("HEAD"), require = 1)
    private void appcompat$bumpNeighborRevision(final CallbackInfo ci) {
        this.appcompat$neighborRevision++;
    }

    // C9 & H3: Safe neighbor scan (chunk-loaded check, !isInvalid check, identity deduplication).
    @Inject(
        method = "computeConnectedInventory()Lgregtech/api/capability/impl/ItemHandlerList;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$computeSafeConnectedInventory(final CallbackInfoReturnable<ItemHandlerList> cir) {
        final MetaTileEntityWorkbench self = (MetaTileEntityWorkbench) (Object) this;
        final World world = self.getWorld();
        final BlockPos pos = self.getPos();
        final List<IItemHandler> rawHandlers = new ArrayList<>();

        if (world != null && pos != null) {
            for (final EnumFacing facing : EnumFacing.VALUES) {
                final BlockPos neighborPos = pos.offset(facing);
                if (!world.isBlockLoaded(neighborPos)) {
                    continue;
                }
                final TileEntity neighbor = self.getNeighbor(facing);
                if (neighbor == null || neighbor.isInvalid()) {
                    continue;
                }
                final IItemHandler handler = neighbor.getCapability(
                    CapabilityItemHandler.ITEM_HANDLER_CAPABILITY,
                    facing.getOpposite()
                );
                if (handler != null) {
                    rawHandlers.add(handler);
                }
            }
        }

        final List<IItemHandler> deduped = GtWorkbenchHelper.deduplicateItemHandlers(rawHandlers);
        this.connectedInventory = new ItemHandlerList(deduped);
        cir.setReturnValue(this.connectedInventory);
    }

    // L1: Do not call writeCustomData on the client inside lazy getCraftingRecipeLogic().
    @Redirect(
        method = "getCraftingRecipeLogic()Lgregtech/common/metatileentities/storage/CraftingRecipeLogic;",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/common/metatileentities/storage/MetaTileEntityWorkbench;writeCustomData(ILjava/util/function/Consumer;)V"
        ),
        require = 1
    )
    private void appcompat$guardWriteCustomDataServerOnly(
        final MetaTileEntityWorkbench instance,
        final int discriminator,
        final Consumer<PacketBuffer> dataWriter
    ) {
        final World world = instance.getWorld();
        if (world != null && !world.isRemote) {
            instance.writeCustomData(discriminator, dataWriter);
        }
    }

    // Bind lazily-created tile recipeLogic to this workbench.
    @Inject(
        method = "getCraftingRecipeLogic()Lgregtech/common/metatileentities/storage/CraftingRecipeLogic;",
        at = @At("RETURN"),
        require = 1
    )
    private void appcompat$bindTileLogic(final CallbackInfoReturnable<CraftingRecipeLogic> cir) {
        final CraftingRecipeLogic logic = cir.getReturnValue();
        if ((Object) logic instanceof RecipeLogicBridge logicBridge) {
            logicBridge.appcompat$bindWorkbench(this);
        }
    }

    // C4, C8, H3: Per-GUI session SyncHandlers + canInteractWith bounds + fresh handlers on open.
    @Inject(
        method = "buildUI(Lcom/cleanroommc/modularui/factory/PosGuiData;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;Lcom/cleanroommc/modularui/screen/UISettings;)Lcom/cleanroommc/modularui/screen/ModularPanel;",
        at = @At("HEAD"),
        require = 1
    )
    private void appcompat$beginSessionBuildUI(
        final PosGuiData guiData,
        final PanelSyncManager syncManager,
        final UISettings settings,
        final CallbackInfoReturnable<ModularPanel> cir
    ) {
        final MetaTileEntityWorkbench self = (MetaTileEntityWorkbench) (Object) this;
        // C8: Enforce validity, same dimension, chunk loaded, and 8-block interaction range.
        settings.canInteractWith(player -> GtWorkbenchHelper.canPlayerInteractWith(
            self.isValid(), self.getWorld(), self.getPos(), player
        ));

        // H3: Always refresh available handlers on open (server computes fresh neighbors; client uses synced size).
        final IItemHandlerModifiable handlers = this.getAvailableHandlers();

        // Save canonical tile fields and swap in isolated per-open session instances for buildUI.
        this.appcompat$savedTileLogic = this.recipeLogic;
        this.appcompat$savedTileMemory = this.recipeMemory;

        final CraftingRecipeLogic sessionLogic = new CraftingRecipeLogic(self.getWorld(), handlers, this.craftingGrid);
        if ((Object) sessionLogic instanceof RecipeLogicBridge logicBridge) {
            logicBridge.appcompat$bindWorkbench(this);
        }

        final CraftingRecipeMemory sessionMemory = new CraftingRecipeMemory(9, this.craftingGrid);
        if ((Object) sessionMemory instanceof RecipeMemoryBridge memoryBridge) {
            memoryBridge.appcompat$bindBacking(this.appcompat$savedTileMemory, this);
        }

        this.appcompat$activeBuildLogic = sessionLogic;
        this.appcompat$activeBuildMemory = sessionMemory;
        this.recipeLogic = sessionLogic;
        this.recipeMemory = sessionMemory;
    }

    @Inject(
        method = "buildUI(Lcom/cleanroommc/modularui/factory/PosGuiData;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;Lcom/cleanroommc/modularui/screen/UISettings;)Lcom/cleanroommc/modularui/screen/ModularPanel;",
        at = @At("RETURN"),
        require = 1
    )
    private void appcompat$endSessionBuildUI(
        final PosGuiData guiData,
        final PanelSyncManager syncManager,
        final UISettings settings,
        final CallbackInfoReturnable<ModularPanel> cir
    ) {
        final MetaTileEntityWorkbench self = (MetaTileEntityWorkbench) (Object) this;
        final boolean isClient = self.getWorld() != null && self.getWorld().isRemote;

        // Always restore canonical tile recipeMemory so NBT save/load and initial sync use canonical state.
        if (this.appcompat$savedTileMemory != null) {
            this.recipeMemory = this.appcompat$savedTileMemory;
        }
        // On server, restore the canonical tile recipeLogic so neighbor updates / other players are undisturbed.
        // On client, keep the active client GUI's logic on this.recipeLogic.
        if (!isClient && this.appcompat$savedTileLogic != null) {
            this.recipeLogic = this.appcompat$savedTileLogic;
        }

        this.appcompat$savedTileLogic = null;
        this.appcompat$savedTileMemory = null;
        this.appcompat$activeBuildLogic = null;
        this.appcompat$activeBuildMemory = null;
    }

    // C4: Capture the session-specific recipeLogic in each CraftingInputSlot's changeListener.
    @Redirect(
        method = "lambda$createCraftingGrid$3(I)Lcom/cleanroommc/modularui/api/widget/IWidget;",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/common/mui/widget/workbench/CraftingInputSlot;changeListener(Lcom/cleanroommc/modularui/widgets/slot/IOnSlotChanged;)Lgregtech/common/mui/widget/workbench/CraftingInputSlot;"
        ),
        require = 1
    )
    private CraftingInputSlot appcompat$bindSessionInputChangeListener(
        final CraftingInputSlot slot,
        final IOnSlotChanged originalListener
    ) {
        final CraftingRecipeLogic capturedLogic = this.appcompat$activeBuildLogic != null
            ? this.appcompat$activeBuildLogic
            : this.recipeLogic;
        return slot.changeListener((newItem, onlyAmountChanged, client, init) -> {
            if (!init && capturedLogic != null) {
                capturedLogic.updateCurrentRecipe();
            }
        });
    }

    // C4: Capture the session-specific recipeLogic in the Clear Grid button's onMousePressed handler.
    @Redirect(
        method = "createCraftingOutput(Lcom/cleanroommc/modularui/factory/PosGuiData;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;)Lcom/cleanroommc/modularui/api/widget/IWidget;",
        at = @At(
            value = "INVOKE",
            target = "Lcom/cleanroommc/modularui/widgets/ButtonWidget;onMousePressed(Lcom/cleanroommc/modularui/api/widget/IGuiAction$MousePressed;)Lcom/cleanroommc/modularui/widgets/ButtonWidget;"
        ),
        require = 1
    )
    private ButtonWidget<?> appcompat$bindSessionClearGridButton(
        final ButtonWidget<?> button,
        final IGuiAction.MousePressed originalHandler
    ) {
        final CraftingRecipeLogic capturedLogic = this.appcompat$activeBuildLogic != null
            ? this.appcompat$activeBuildLogic
            : this.recipeLogic;
        return button.onMousePressed(mouseButton -> {
            if (capturedLogic != null) {
                capturedLogic.clearCraftingGrid();
            }
            return true;
        });
    }

    // C7: Remove server-only non-empty-first sort in createInventoryPage so server & client slot
    // indices match 1:1 in ModularContainer.
    @Redirect(
        method = "createInventoryPage(Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;)Lcom/cleanroommc/modularui/api/widget/IWidget;",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/List;sort(Ljava/util/Comparator;)V"
        ),
        require = 1
    )
    private void appcompat$preserveDeterministicInventoryPageOrder(
        final List<ItemSlot> list,
        final Comparator<ItemSlot> comparator
    ) {
        // Intentionally no-op: keep index order 0..N-1 identical on both server and client.
    }

    // H3: Disable stale inventory-page slots if connectedInventory was replaced (neighbor changed) or shrank.
    @Inject(
        method = "lambda$createInventoryPage$7(Lcom/cleanroommc/modularui/widgets/slot/ItemSlot;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$guardStaleConnectedSlot(
        final ItemSlot itemSlot,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        if (this.connectedInventory == null || itemSlot == null || itemSlot.getSlot() == null) {
            cir.setReturnValue(false);
            return;
        }
        final IItemHandler slotHandler = itemSlot.getSlot().getItemHandler();
        final int slotIndex = itemSlot.getSlot().getSlotIndex();
        final boolean valid = slotHandler == this.connectedInventory
            && slotIndex >= 0
            && slotIndex < this.connectedInventory.getSlots();
        cir.setReturnValue(valid);
    }
}
