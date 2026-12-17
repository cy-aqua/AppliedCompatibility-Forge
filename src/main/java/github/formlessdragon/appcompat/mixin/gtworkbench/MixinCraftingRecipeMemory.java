package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.network.NetworkUtils;
import com.cleanroommc.modularui.utils.MouseData;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import github.formlessdragon.appcompat.bridge.craftingstation.GtRecipeMemoryPolicy;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.MemorizedRecipeBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.RecipeMemoryBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.WorkbenchBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchRuntimeBridge;
import gregtech.common.metatileentities.storage.CraftingRecipeLogic;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory.MemorizedRecipe;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/**
 * Fixes GregTech #2901 {@link CraftingRecipeMemory} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>C4:</b> Session instances share the canonical tile's {@code memorizedRecipes[]} array
 *     and revision counter while keeping their own {@code PanelSyncManager}, so all open players
 *     stay synchronized and closing one player's UI never disposes another's.</li>
 *     <li><b>H1:</b> Marks the workbench dirty on memorize, lock toggle, remove, and load.</li>
 *     <li><b>H2:</b> Uses NBT-aware {@link GtRecipeMemoryPolicy} so distinct NBT outputs never
 *     collide/overwrite.</li>
 *     <li><b>H7:</b> Locked slots (including slot 0) are never displaced or deleted; lock/remove
 *     updates are synced to all open viewers; {@code readRecipes} clears stale slots first.</li>
 *     <li><b>M6:</b> Bounds-checks NBT/packet slot indices and keeps {@code loadRecipe} sync clean.</li>
 * </ul>
 */
@Mixin(value = CraftingRecipeMemory.class, remap = false)
public abstract class MixinCraftingRecipeMemory extends SyncHandler implements RecipeMemoryBridge {

    @Shadow
    @Final
    @Mutable
    private MemorizedRecipe[] memorizedRecipes;

    @Shadow
    @Final
    private IItemHandlerModifiable craftingMatrix;

    @Shadow
    public abstract void writeRecipes(PacketBuffer buffer);

    @Shadow
    public abstract MemorizedRecipe removeRecipe(int index);

    @Shadow
    public abstract void loadRecipe(int index);

    @Shadow
    public abstract CraftingRecipeLogic getRecipeLogic();

    @Unique
    private CraftingRecipeMemory appcompat$canonical;

    @Unique
    private WorkbenchBridge appcompat$workbench;

    @Unique
    private int appcompat$revision;

    @Unique
    private int appcompat$lastSyncedRevision = -1;

    @Override
    public void appcompat$bindBacking(final Object canonicalMemory, final WorkbenchBridge workbench) {
        this.appcompat$workbench = workbench;
        if (canonicalMemory instanceof CraftingRecipeMemory backing
            && backing != (Object) this
            && (Object) backing instanceof RecipeMemoryBridge backingBridge) {
            this.appcompat$canonical = backing;
            // Share the canonical tile's backing array so all viewers see identical state.
            final Object[] shared = backingBridge.appcompat$getMemorizedRecipesArray();
            if (shared instanceof MemorizedRecipe[] typedArray) {
                this.memorizedRecipes = typedArray;
            }
            backingBridge.appcompat$ensureWorkbenchBound(workbench);
        }
    }

    @Unique
    private RecipeMemoryBridge appcompat$owner() {
        if (this.appcompat$canonical != null
            && (Object) this.appcompat$canonical instanceof RecipeMemoryBridge canonicalBridge) {
            return canonicalBridge;
        }
        return this;
    }

    @Override
    public Object[] appcompat$getMemorizedRecipesArray() {
        return this.memorizedRecipes;
    }

    @Override
    public void appcompat$ensureWorkbenchBound(final WorkbenchBridge workbench) {
        if (this.appcompat$workbench == null && workbench != null) {
            this.appcompat$workbench = workbench;
        }
    }

    @Override
    public int appcompat$getLocalRevision() {
        return this.appcompat$revision;
    }

    @Override
    public int appcompat$incrementLocalRevision() {
        return ++this.appcompat$revision;
    }

    @Override
    public void appcompat$markLocalDirty() {
        if (this.appcompat$workbench != null) {
            this.appcompat$workbench.appcompat$markWorkbenchDirty();
        }
    }

    @Override
    public int appcompat$getRevision() {
        return this.appcompat$owner().appcompat$getLocalRevision();
    }

    @Override
    public void appcompat$bumpRevision() {
        final RecipeMemoryBridge owner = this.appcompat$owner();
        owner.appcompat$incrementLocalRevision();
        owner.appcompat$markLocalDirty();
        if (owner != this) {
            this.appcompat$markLocalDirty();
        }
    }

    @Override
    public void appcompat$markDirty() {
        final RecipeMemoryBridge owner = this.appcompat$owner();
        owner.appcompat$markLocalDirty();
        if (owner != this) {
            this.appcompat$markLocalDirty();
        }
    }

    @Override
    public void appcompat$syncFullNow() {
        if (this.isValid()) {
            this.appcompat$lastSyncedRevision = this.appcompat$getRevision();
            final CraftingRecipeMemory self = (CraftingRecipeMemory) (Object) this;
            this.syncToClient(1, self::writeRecipes); // UPDATE_RECIPES
        }
    }

    // C4 & H7: Automatically push full recipe memory snapshot to any viewer whose revision lags.
    @Override
    public void detectAndSendChanges(final boolean init) {
        final int rev = this.appcompat$getRevision();
        if (init || this.appcompat$lastSyncedRevision != rev) {
            this.appcompat$syncFullNow();
        }
    }

    // H2 & H7: NBT-aware, locked-slot-safe recipe memorization + revision bump for all viewers.
    @Inject(
        method = "findOrCreateRecipe(Lnet/minecraft/item/ItemStack;)Lgregtech/common/metatileentities/storage/CraftingRecipeMemory$MemorizedRecipe;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$findOrCreateRecipeSafe(
        final ItemStack result,
        final CallbackInfoReturnable<MemorizedRecipe> cir
    ) {
        final GtRecipeMemoryPolicy.MemoryEntry[] view = new GtRecipeMemoryPolicy.MemoryEntry[this.memorizedRecipes.length];
        for (int i = 0; i < this.memorizedRecipes.length; i++) {
            view[i] = (GtRecipeMemoryPolicy.MemoryEntry) (Object) this.memorizedRecipes[i];
        }
        final int slot = GtRecipeMemoryPolicy.findOrAllocateSlot(view, result, (idx, output) -> {
            final MemorizedRecipe created = GtWorkbenchRuntimeBridge.createMemorizedRecipe(idx);
            final MemorizedRecipeBridge bridge = (MemorizedRecipeBridge) (Object) created;
            bridge.appcompat$initialize(output);
            return bridge;
        });
        for (int i = 0; i < this.memorizedRecipes.length; i++) {
            this.memorizedRecipes[i] = (MemorizedRecipe) (Object) view[i];
        }
        cir.setReturnValue(slot >= 0 ? this.memorizedRecipes[slot] : null);
    }

    // H1 & H7: Bump revision after notifyRecipePerformed so every viewer receives updated memory.
    @Inject(
        method = "notifyRecipePerformed(Lnet/minecraftforge/items/IItemHandler;Lnet/minecraft/item/ItemStack;)V",
        at = @At("TAIL"),
        require = 1
    )
    private void appcompat$syncAfterNotifyPerformed(
        final IItemHandler craftingGrid,
        final ItemStack result,
        final CallbackInfo ci
    ) {
        this.appcompat$bumpRevision();
        this.appcompat$syncFullNow();
    }

    // H7: Clear all stale slots BEFORE reading snapshot in readRecipes, and bounds-check indices.
    @Inject(
        method = "readRecipes(Lnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readRecipesClearsStale(final PacketBuffer buf, final CallbackInfo ci) {
        Arrays.fill(this.memorizedRecipes, null);
        final int count = buf.readByte() & 0xFF;
        for (int i = 0; i < count; i++) {
            final int slot = buf.readByte() & 0xFF;
            final ItemStack result = NetworkUtils.readItemStack(buf);
            final int timesUsed = buf.readInt();
            final boolean locked = buf.readBoolean();
            if (!GtRecipeMemoryPolicy.isValidSlot(slot, this.memorizedRecipes.length)) {
                continue;
            }
            final MemorizedRecipe entry = GtWorkbenchRuntimeBridge.createMemorizedRecipe(slot);
            ((MemorizedRecipeBridge) (Object) entry).appcompat$initialize(result);
            entry.timesUsed = timesUsed;
            entry.setRecipeLocked(locked);
            this.memorizedRecipes[slot] = entry;
        }
        ci.cancel();
    }

    // H1, H7, M6: Bounds-check slot index, mark dirty, and sync lock/delete back to ALL clients.
    @Inject(
        method = "readOnServer(ILnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readOnServerSafe(final int id, final PacketBuffer buf, final CallbackInfo ci) {
        if (id == 1) { // UPDATE_RECIPES request
            this.appcompat$syncFullNow();
            ci.cancel();
            return;
        }
        if (id == 2) { // MOUSE_CLICK
            final int slotIndex = buf.readByte() & 0xFF;
            final MouseData data = MouseData.readPacket(buf);
            if (!GtRecipeMemoryPolicy.isValidSlot(slotIndex, this.memorizedRecipes.length)) {
                ci.cancel();
                return;
            }
            final MemorizedRecipe recipe = this.memorizedRecipes[slotIndex];
            if (recipe == null) {
                // Ensure desynced client clears ghost slot.
                this.appcompat$syncFullNow();
                ci.cancel();
                return;
            }
            if (data.shift && data.mouseButton == 0) {
                recipe.setRecipeLocked(!recipe.isRecipeLocked());
                this.appcompat$bumpRevision();
                this.appcompat$syncFullNow();
            } else if (data.mouseButton == 0) {
                this.loadRecipe(slotIndex);
                this.appcompat$markDirty();
            } else if (data.mouseButton == 1 && !recipe.isRecipeLocked()) {
                this.removeRecipe(slotIndex);
                this.appcompat$bumpRevision();
                this.appcompat$syncFullNow();
            }
            ci.cancel();
        }
    }

    // M6: Guard loadRecipe bounds and ensure grid slots are synced cleanly.
    @Inject(method = "loadRecipe(I)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$guardLoadRecipeBounds(final int index, final CallbackInfo ci) {
        if (!GtRecipeMemoryPolicy.isValidSlot(index, this.memorizedRecipes.length)) {
            ci.cancel();
        }
    }

    // M6: Bounds-check slot indices in deserializeNBT and clear previous contents.
    @Inject(method = "deserializeNBT(Lnet/minecraft/nbt/NBTTagCompound;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$deserializeNbtBoundsChecked(final NBTTagCompound compound, final CallbackInfo ci) {
        Arrays.fill(this.memorizedRecipes, null);
        if (compound == null) {
            ci.cancel();
            return;
        }
        final NBTTagList list = compound.getTagList("Memory", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            final NBTTagCompound entryTag = list.getCompoundTagAt(i);
            final int slot = entryTag.getInteger("Slot");
            if (!GtRecipeMemoryPolicy.isValidSlot(slot, this.memorizedRecipes.length)) {
                continue;
            }
            final NBTTagCompound recipeTag = entryTag.getCompoundTag("Recipe");
            this.memorizedRecipes[slot] = appcompat$deserializeEntrySafe(recipeTag, slot);
        }
        this.appcompat$bumpRevision();
        ci.cancel();
    }

    @Unique
    private static MemorizedRecipe appcompat$deserializeEntrySafe(final NBTTagCompound recipeTag, final int slot) {
        final MemorizedRecipe entry = GtWorkbenchRuntimeBridge.createMemorizedRecipe(slot);
        final ItemStack result = new ItemStack(recipeTag.getCompoundTag("Result"));
        final MemorizedRecipeBridge accessor = (MemorizedRecipeBridge) (Object) entry;
        accessor.appcompat$initialize(result);
        entry.setRecipeLocked(recipeTag.getBoolean("Locked"));
        entry.timesUsed = recipeTag.getInteger("TimesUsed");
        final net.minecraftforge.items.ItemStackHandler temp = new net.minecraftforge.items.ItemStackHandler(9);
        temp.deserializeNBT(recipeTag.getCompoundTag("Matrix"));
        accessor.appcompat$updateCraftingMatrix(temp);
        return entry;
    }

    // M6 & C4: Guard readOnClient against out-of-bounds indices and disposed syncManager.
    @Inject(
        method = "readOnClient(ILnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readOnClientSafe(final int id, final PacketBuffer buf, final CallbackInfo ci) {
        if (id == 6) { // UPDATE_LOGIC
            if (this.isValid()) {
                final CraftingRecipeLogic logic = this.getRecipeLogic();
                if (logic != null) {
                    logic.updateCurrentRecipe();
                }
            }
            ci.cancel();
        } else if (id == 2) { // REMOVE_RECIPE
            final int idx = buf.readByte() & 0xFF;
            if (GtRecipeMemoryPolicy.isValidSlot(idx, this.memorizedRecipes.length)) {
                this.removeRecipe(idx);
            }
            ci.cancel();
        }
    }
}
