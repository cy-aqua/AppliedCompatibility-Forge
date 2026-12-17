package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.network.NetworkUtils;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.RecipeLogicBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.WorkbenchBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchHelper;
import gregtech.common.metatileentities.storage.CachedRecipeData;
import gregtech.common.metatileentities.storage.CraftingRecipeLogic;
import gregtech.common.mui.widget.workbench.CraftingInputSlot;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.World;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Fixes GregTech #2901 {@link CraftingRecipeLogic} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>C1:</b> Re-plans against live slot contents on every craft so shift-click never
 *     consumes empty buckets/cells left behind by earlier iterations.</li>
 *     <li><b>C2:</b> Reserves at most one handler slot per grid slot and only consumes/damages
 *     reserved slots — extra tools/containers are never touched.</li>
 *     <li><b>C4:</b> Uses per-session JDK maps and workbench neighbor-revision tracking so multiple
 *     viewers never corrupt each other's slot maps or availability state.</li>
 *     <li><b>C6:</b> Uses {@code IRecipe.getRemainingItems(actualMatrix)}, extracts via
 *     {@code extractItem(..., false)}, and returns/drops overflow container items safely.</li>
 *     <li><b>H1, H2, H4, H5, H6, H9, M4, M7, L4:</b> NBT-aware matching, safe
 *     {@code ItemGTToolbelt} player cast &amp; ThreadLocal cleanup, fresh output computation on
 *     NBT changes, bounds-checked packet reads, dirty marking, zero unbounded
 *     {@code replaceAttemptMap} growth, and complete {@code InventoryCrafting} wrapper.</li>
 * </ul>
 * <p>
 * Intentionally references zero {@code it.unimi.dsi.fastutil} types to avoid ShadowJar relocation
 * mismatches against GregTech's unrelocated fastutil signatures.
 */
@Mixin(value = CraftingRecipeLogic.class, remap = false)
public abstract class MixinCraftingRecipeLogic extends SyncHandler implements RecipeLogicBridge {

    @Shadow
    @Final
    private World world;

    @Shadow
    private IItemHandlerModifiable availableHandlers;

    @Shadow
    @Final
    private InventoryCrafting craftingMatrix;

    @Shadow
    @Final
    private IInventory craftingResultInventory;

    @Shadow
    @Final
    private CachedRecipeData cachedRecipeData;

    @Shadow
    @Final
    private CraftingInputSlot[] inputSlots;

    @Shadow
    public abstract void updateCurrentRecipe();

    @Shadow
    public abstract IRecipe getCachedRecipe();

    @Unique
    private WorkbenchBridge appcompat$workbench;

    @Unique
    private int appcompat$seenNeighborRevision = -1;

    @Unique
    private final Map<Integer, Integer> appcompat$slotMap = new HashMap<>();

    @Unique
    private ItemStack appcompat$lastCraftedOutput = ItemStack.EMPTY;

    @Unique
    private boolean appcompat$lastAllMatched;

    @Override
    public void appcompat$bindWorkbench(final WorkbenchBridge workbench) {
        this.appcompat$workbench = workbench;
        if (workbench != null) {
            this.appcompat$seenNeighborRevision = workbench.appcompat$getNeighborRevision();
        }
    }

    @Override
    public ItemStack appcompat$getLastCraftedOutput() {
        return this.appcompat$lastCraftedOutput;
    }

    @Override
    public IRecipe appcompat$getCachedRecipeSafe() {
        return this.cachedRecipeData != null ? this.cachedRecipeData.getRecipe() : null;
    }

    @Override
    public InventoryCrafting appcompat$getCraftingMatrixSafe() {
        return this.craftingMatrix;
    }

    @Override
    public boolean appcompat$hasValidRecipeAndOutput() {
        final IRecipe recipe = this.appcompat$getCachedRecipeSafe();
        if (recipe == null || !this.cachedRecipeData.matches(this.craftingMatrix, this.world)) {
            return false;
        }
        final ItemStack out = this.craftingResultInventory.getStackInSlot(0);
        return out != null && !out.isEmpty();
    }

    @Unique
    private void appcompat$syncLiveHandlersIfNeeded() {
        if (this.appcompat$workbench != null && this.world != null && !this.world.isRemote) {
            final int rev = this.appcompat$workbench.appcompat$getNeighborRevision();
            if (rev != this.appcompat$seenNeighborRevision || this.availableHandlers == null) {
                this.availableHandlers = this.appcompat$workbench.appcompat$getLiveAvailableHandlers();
                this.appcompat$seenNeighborRevision = rev;
            }
        }
    }

    @Unique
    @Nullable
    private EntityPlayer appcompat$getSessionPlayerSafe() {
        try {
            if (!this.isValid()) {
                return null;
            }
            final PanelSyncManager manager = this.getSyncManager();
            return manager != null ? manager.getPlayer() : null;
        } catch (final Throwable ignored) {
            return null;
        }
    }

    @Unique
    private static volatile boolean appcompat$toolbeltResolved;

    @Unique
    private static volatile Class<?> appcompat$toolbeltClass;

    @Unique
    private static volatile Method appcompat$setCraftingSlotMethod;

    @Unique
    private static void appcompat$ensureToolbeltResolved() {
        if (appcompat$toolbeltResolved) {
            return;
        }
        try {
            final Class<?> cls = Class.forName("gregtech.api.items.toolitem.ItemGTToolbelt");
            final Method method = cls.getMethod("setCraftingSlot", int.class, EntityPlayerMP.class);
            appcompat$toolbeltClass = cls;
            appcompat$setCraftingSlotMethod = method;
        } catch (final Throwable ignored) {
            appcompat$toolbeltClass = null;
            appcompat$setCraftingSlotMethod = null;
        } finally {
            appcompat$toolbeltResolved = true;
        }
    }

    @Unique
    private GtWorkbenchHelper.ToolbeltSlotCallback appcompat$createToolbeltCallback(@Nullable final EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP mp)) {
            return null;
        }
        appcompat$ensureToolbeltResolved();
        final Class<?> beltClass = appcompat$toolbeltClass;
        final Method setSlotMethod = appcompat$setCraftingSlotMethod;
        if (beltClass == null || setSlotMethod == null) {
            return null;
        }
        final Map<Integer, Integer> slotMap = this.appcompat$slotMap;
        return (handlerSlot, stack) -> {
            if (stack != null && !stack.isEmpty() && beltClass.isInstance(stack.getItem())) {
                final Integer mapped = slotMap.get(handlerSlot);
                if (mapped != null) {
                    try {
                        setSlotMethod.invoke(null, mapped, mp);
                    } catch (final Throwable ignored) {
                    }
                }
            }
        };
    }

    @Unique
    private static void appcompat$clearToolbeltThreadLocals() {
        final Method setSlotMethod = appcompat$setCraftingSlotMethod;
        if (setSlotMethod != null) {
            try {
                setSlotMethod.invoke(null, Integer.valueOf(0), null);
            } catch (final Throwable ignored) {
            }
        }
    }

    @Override
    public void appcompat$refreshAvailabilityNow() {
        this.appcompat$syncLiveHandlersIfNeeded();
        final EntityPlayer player = this.appcompat$getSessionPlayerSafe();
        final GtWorkbenchHelper.ToolbeltSlotCallback callback = this.appcompat$createToolbeltCallback(player);
        try {
            final GtWorkbenchHelper.CraftPlan plan = GtWorkbenchHelper.planCraft(
                this.appcompat$getCachedRecipeSafe(),
                this.craftingMatrix,
                this.world,
                this.availableHandlers,
                callback
            );
            this.appcompat$lastAllMatched = plan.allMatched;
            for (int i = 0; i < 9 && i < this.inputSlots.length; i++) {
                final CraftingInputSlot slot = this.inputSlots[i];
                if (slot != null) {
                    slot.hasIngredients = plan.slotHasIngredients[i];
                }
            }
        } finally {
            appcompat$clearToolbeltThreadLocals();
        }
    }

    @Override
    public ItemStack appcompat$performRecipeAndGetOutput(final EntityPlayer player) {
        this.appcompat$syncLiveHandlersIfNeeded();
        this.updateCurrentRecipe();
        final IRecipe recipe = this.appcompat$getCachedRecipeSafe();
        if (recipe == null || !this.cachedRecipeData.matches(this.craftingMatrix, this.world)) {
            this.appcompat$lastCraftedOutput = ItemStack.EMPTY;
            return ItemStack.EMPTY;
        }

        final GtWorkbenchHelper.ToolbeltSlotCallback callback = this.appcompat$createToolbeltCallback(player);
        final ItemStack crafted;
        try {
            crafted = GtWorkbenchHelper.executeCraft(
                recipe,
                this.craftingMatrix,
                this.world,
                this.availableHandlers,
                player,
                callback
            );
        } finally {
            appcompat$clearToolbeltThreadLocals();
        }

        this.appcompat$lastCraftedOutput = crafted;
        if (!crafted.isEmpty()) {
            if (this.appcompat$workbench != null) {
                this.appcompat$workbench.appcompat$markWorkbenchDirty();
            }
            // Refresh availability immediately so consecutive shift-clicks/rapid clicks see updated state.
            this.appcompat$refreshAvailabilityNow();
        }
        return crafted;
    }

    // C4 & H4: Maintain per-session slotMap without fastutil.
    @Inject(method = "updateSlotMap(II)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$updateSlotMap(final int offset, final int slot, final CallbackInfo ci) {
        this.appcompat$slotMap.put(offset + slot, this.appcompat$slotMap.size());
        ci.cancel();
    }

    @Inject(method = "clearSlotMap()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$clearSlotMap(final CallbackInfo ci) {
        this.appcompat$slotMap.clear();
        ci.cancel();
    }

    // H5 & M4: Always re-evaluate recipe and recompute output on grid/NBT changes.
    @Inject(method = "updateCurrentRecipe()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$updateCurrentRecipeAlwaysFresh(final CallbackInfo ci) {
        final IRecipe matched = CraftingManager.findMatchingRecipe(this.craftingMatrix, this.world);
        if (matched != null) {
            this.cachedRecipeData.setRecipe(matched);
            final ItemStack result = matched.getCraftingResult(this.craftingMatrix);
            this.craftingResultInventory.setInventorySlotContents(
                0,
                result == null ? ItemStack.EMPTY : result.copy()
            );
        } else {
            this.cachedRecipeData.setRecipe(null);
            this.craftingResultInventory.setInventorySlotContents(0, ItemStack.EMPTY);
        }
        ci.cancel();
    }

    // C1, C2, C6, H2, H4, H5, H6: Route performRecipe() through atomic NBT-aware execution.
    @Inject(method = "performRecipe()Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$performRecipeAtomic(final CallbackInfoReturnable<Boolean> cir) {
        final ItemStack crafted = this.appcompat$performRecipeAndGetOutput(this.appcompat$getSessionPlayerSafe());
        cir.setReturnValue(!crafted.isEmpty());
    }

    @Inject(method = "attemptMatchRecipe()Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$attemptMatchRecipeLive(final CallbackInfoReturnable<Boolean> cir) {
        this.appcompat$refreshAvailabilityNow();
        cir.setReturnValue(this.appcompat$lastAllMatched);
    }

    // C4, H2, H4, H6, M4: Per-session availability tick sync without mutating craftingGrid or leaking replaceAttemptMap.
    @Inject(method = "detectAndSendChanges(Z)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$detectAndSendChangesSafe(final boolean init, final CallbackInfo ci) {
        this.appcompat$syncLiveHandlersIfNeeded();
        final IRecipe recipe = this.appcompat$getCachedRecipeSafe();
        if (recipe == null || !this.cachedRecipeData.matches(this.craftingMatrix, this.world)) {
            boolean anyReset = false;
            for (int i = 0; i < 9 && i < this.inputSlots.length; i++) {
                final CraftingInputSlot slot = this.inputSlots[i];
                if (slot != null && !slot.hasIngredients) {
                    slot.hasIngredients = true;
                    anyReset = true;
                }
            }
            if ((anyReset || init) && this.isValid()) {
                this.syncToClient(2); // RESET_INGREDIENTS
            }
            this.appcompat$lastAllMatched = false;
            ci.cancel();
            return;
        }

        final EntityPlayer player = this.appcompat$getSessionPlayerSafe();
        final GtWorkbenchHelper.ToolbeltSlotCallback callback = this.appcompat$createToolbeltCallback(player);
        final GtWorkbenchHelper.CraftPlan plan;
        try {
            plan = GtWorkbenchHelper.planCraft(
                recipe,
                this.craftingMatrix,
                this.world,
                this.availableHandlers,
                callback
            );
        } finally {
            appcompat$clearToolbeltThreadLocals();
        }
        this.appcompat$lastAllMatched = plan.allMatched;

        final int[] changedIndices = new int[9];
        final boolean[] changedValues = new boolean[9];
        int changedCount = 0;
        for (int i = 0; i < 9 && i < this.inputSlots.length; i++) {
            final CraftingInputSlot slot = this.inputSlots[i];
            if (slot == null) {
                continue;
            }
            final boolean nowHas = plan.slotHasIngredients[i];
            if (init || slot.hasIngredients != nowHas) {
                slot.hasIngredients = nowHas;
                changedIndices[changedCount] = i;
                changedValues[changedCount] = nowHas;
                changedCount++;
            }
        }

        if (changedCount > 0 && this.isValid()) {
            final int countToSend = changedCount;
            this.syncToClient(1, buf -> { // UPDATE_INGREDIENTS
                buf.writeByte(countToSend);
                for (int k = 0; k < countToSend; k++) {
                    buf.writeByte(changedIndices[k]);
                    buf.writeBoolean(changedValues[k]);
                }
            });
        }
        ci.cancel();
    }

    // H1 & H9: Bounds-check size and clamp stacks in readOnServer(UPDATE_MATRIX).
    @Inject(
        method = "readOnServer(ILnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readOnServerSafe(final int id, final PacketBuffer buf, final CallbackInfo ci) {
        if (id == 0) { // UPDATE_MATRIX
            final int size = buf.readVarInt();
            final int maxSlots = this.craftingMatrix.getSizeInventory();
            if (size >= 0 && size <= maxSlots) {
                for (int i = 0; i < size; i++) {
                    final ItemStack read = NetworkUtils.readItemStack(buf);
                    if (read == null || read.isEmpty()) {
                        this.craftingMatrix.setInventorySlotContents(i, ItemStack.EMPTY);
                    } else {
                        final ItemStack single = read.copy();
                        single.setCount(1);
                        this.craftingMatrix.setInventorySlotContents(i, single);
                    }
                }
                this.updateCurrentRecipe();
                if (this.appcompat$workbench != null) {
                    this.appcompat$workbench.appcompat$markWorkbenchDirty();
                }
            }
        }
        ci.cancel();
    }

    // L4: Null-check and bounds-check inputSlots[idx] in readOnClient.
    @Inject(
        method = "readOnClient(ILnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readOnClientSafe(final int id, final PacketBuffer buf, final CallbackInfo ci) {
        if (id == 1) { // UPDATE_INGREDIENTS
            final int count = buf.readByte() & 0xFF;
            for (int i = 0; i < count; i++) {
                final int idx = buf.readByte() & 0xFF;
                final boolean has = buf.readBoolean();
                if (idx < this.inputSlots.length && this.inputSlots[idx] != null) {
                    this.inputSlots[idx].hasIngredients = has;
                }
            }
            ci.cancel();
        } else if (id == 2) { // RESET_INGREDIENTS
            for (int i = 0; i < this.inputSlots.length; i++) {
                if (this.inputSlots[i] != null) {
                    this.inputSlots[i].hasIngredients = true;
                }
            }
            ci.cancel();
        } else if (id == 3) { // SYNC_STACK
            final ItemStack cursor = NetworkUtils.readItemStack(buf);
            if (this.isValid() && this.getSyncManager() != null) {
                this.getSyncManager().setCursorItem(cursor);
            }
            ci.cancel();
        }
    }

    // H1: Mark dirty when fillCraftingGrid runs on server.
    @Inject(method = "fillCraftingGrid(Ljava/util/Map;)V", at = @At("TAIL"), require = 1)
    private void appcompat$markDirtyOnFillGrid(final Map<Integer, ItemStack> ingredients, final CallbackInfo ci) {
        if (this.world != null && !this.world.isRemote && this.appcompat$workbench != null) {
            this.appcompat$workbench.appcompat$markWorkbenchDirty();
        }
    }

    // M7: Return a complete InventoryCrafting wrapper implementing isEmpty/decrStackSize/removeStackFromSlot/clear.
    @Inject(
        method = "wrapHandler(Lnet/minecraftforge/items/IItemHandlerModifiable;)Lnet/minecraft/inventory/InventoryCrafting;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private static void appcompat$wrapHandlerFull(
        final IItemHandlerModifiable handler,
        final CallbackInfoReturnable<InventoryCrafting> cir
    ) {
        cir.setReturnValue(GtWorkbenchHelper.createFullCraftingMatrix(handler));
    }
}
