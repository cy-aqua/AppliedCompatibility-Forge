package github.formlessdragon.appcompat.bridge.craftingstation;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Pure-Java helpers for the standalone {@code craftingstation-0.1.8a.jar} fixes (item:144 Phase 2).
 * <p>
 * Covers all 7 audited issues:
 * <ul>
 *     <li><b>CS-C1:</b> Proper {@code canInteractWith} bounds (valid TE, chunk loaded, same world,
 *     distance <= 8 blocks).</li>
 *     <li><b>CS-H1:</b> {@code markDirty()} propagation on grid changes.</li>
 *     <li><b>CS-H2:</b> Exact full-fit check / remainder rescue on shift-click of output slot 0 so
 *     partial inventory space never voids unmerged multi-output items.</li>
 *     <li><b>CS-H3:</b> Safe {@code getRemainingItems} fallback to
 *     {@link CraftingManager#getRemainingItems(InventoryCrafting, World)} instead of empty
 *     {@code super.stackList}.</li>
 *     <li><b>CS-M1/M2/L1:</b> Eliminated double-counted {@code amountCrafted}, stdout spam, and
 *     unsafe client chest mutation.</li>
 * </ul>
 */
public final class CraftingStationModHelper {

    public static final double MAX_INTERACT_DISTANCE_SQ = 64.0D;

    private CraftingStationModHelper() {
    }

    /**
     * CS-C1: replaces hardcoded {@code return true} in {@code CraftingStationContainer.canInteractWith}.
     */
    public static boolean canInteractWith(
        @Nullable final TileEntity tileEntity,
        @Nullable final World world,
        @Nullable final EntityPlayer player
    ) {
        if (tileEntity == null || tileEntity.isInvalid() || world == null || player == null) {
            return false;
        }
        final BlockPos pos = tileEntity.getPos();
        if (pos == null || player.world != world || !world.isBlockLoaded(pos)) {
            return false;
        }
        if (world.getTileEntity(pos) != tileEntity) {
            return false;
        }
        return player.getDistanceSq(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= MAX_INTERACT_DISTANCE_SQ;
    }

    /**
     * CS-H3: returns remaining items from {@code lastRecipe} if it still matches, otherwise falls
     * back to {@link CraftingManager#getRemainingItems(InventoryCrafting, World)} instead of the
     * always-empty {@code InventoryCrafting.stackList}.
     */
    public static NonNullList<ItemStack> getRemainingItemsSafe(
        @Nullable final IRecipe lastRecipe,
        final InventoryCrafting matrix,
        @Nullable final World world
    ) {
        if (lastRecipe != null && lastRecipe.matches(matrix, world)) {
            return lastRecipe.getRemainingItems(matrix);
        }
        if (world != null) {
            return CraftingManager.getRemainingItems(matrix, world);
        }
        final NonNullList<ItemStack> fallback = NonNullList.withSize(matrix.getSizeInventory(), ItemStack.EMPTY);
        for (int i = 0; i < fallback.size(); i++) {
            final ItemStack stack = matrix.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem().hasContainerItem(stack)) {
                fallback.set(i, stack.getItem().getContainerItem(stack));
            }
        }
        return fallback;
    }

    /**
     * CS-H2: checks whether the full {@code output} stack can fit into the destination slots
     * (player inventory and optional side container) before consuming crafting ingredients on
     * shift-click of slot 0.
     */
    public static boolean canFitFullOutput(
        final List<Slot> inventorySlots,
        final ItemStack output,
        final int sideStart,
        final int sideEnd,
        final int playerStart,
        final int playerEnd
    ) {
        if (inventorySlots == null || output == null || output.isEmpty()) {
            return false;
        }
        int remaining = output.getCount();
        final int itemMax = output.getMaxStackSize();

        // 1. Existing partial stacks in side container + player inventory
        remaining = subtractAvailableCapacity(inventorySlots, output, itemMax, sideStart, sideEnd, true, remaining);
        if (remaining <= 0) {
            return true;
        }
        remaining = subtractAvailableCapacity(inventorySlots, output, itemMax, playerStart, playerEnd, true, remaining);
        if (remaining <= 0) {
            return true;
        }
        // 2. Empty slots in player inventory + side container
        remaining = subtractAvailableCapacity(inventorySlots, output, itemMax, playerStart, playerEnd, false, remaining);
        if (remaining <= 0) {
            return true;
        }
        remaining = subtractAvailableCapacity(inventorySlots, output, itemMax, sideStart, sideEnd, false, remaining);
        return remaining <= 0;
    }

    private static int subtractAvailableCapacity(
        final List<Slot> slots,
        final ItemStack stack,
        final int itemMax,
        final int start,
        final int end,
        final boolean existingOnly,
        int remaining
    ) {
        final int safeStart = Math.max(0, start);
        final int safeEnd = Math.min(slots.size(), end);
        for (int i = safeStart; i < safeEnd && remaining > 0; i++) {
            final Slot slot = slots.get(i);
            if (slot == null || !slot.isItemValid(stack)) {
                continue;
            }
            final ItemStack current = slot.getStack();
            final int limit = Math.min(slot.getItemStackLimit(stack), itemMax);
            if (existingOnly) {
                if (!current.isEmpty() && ItemHandlerHelper.canItemStacksStack(stack, current)) {
                    final int free = limit - current.getCount();
                    if (free > 0) {
                        remaining -= free;
                    }
                }
            } else if (current.isEmpty() && limit > 0) {
                remaining -= limit;
            }
        }
        return remaining;
    }

    /**
     * CS-H1: creates an {@link ItemStackHandler} outside any mixin package that marks the owning
     * {@link TileEntity} dirty whenever a crafting grid slot changes.
     */
    public static ItemStackHandler createDirtyMarkingInputHandler(
        final int size,
        @Nullable final TileEntity tileEntity
    ) {
        return new DirtyMarkingItemStackHandler(size, tileEntity);
    }

    private static final class DirtyMarkingItemStackHandler extends ItemStackHandler {

        @Nullable
        private final TileEntity tileEntity;

        private DirtyMarkingItemStackHandler(final int size, @Nullable final TileEntity tileEntity) {
            super(size);
            this.tileEntity = tileEntity;
        }

        @Override
        protected void onContentsChanged(final int slot) {
            super.onContentsChanged(slot);
            if (this.tileEntity != null) {
                this.tileEntity.markDirty();
            }
        }
    }

    /**
     * CS-H2 safety net: if any unmerged remainder still exists after shift-clicking output slot 0,
     * give it to the player or drop it at their feet instead of discarding it into the overwritten
     * craftResult slot.
     */
    public static void rescueOutputRemainder(@Nullable final EntityPlayer player, @Nullable final ItemStack remainder) {
        if (player == null || remainder == null || remainder.isEmpty()) {
            return;
        }
        final ItemStack copy = remainder.copy();
        remainder.setCount(0);
        if (!player.inventory.addItemStackToInventory(copy) && !copy.isEmpty()) {
            player.dropItem(copy, false);
        }
    }
}
