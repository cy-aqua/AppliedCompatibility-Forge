package github.formlessdragon.appcompat.bridge.craftingstation;

import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.StackKey;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Core pure-Java crafting, container-item, slot-transfer, and interaction-bounds helpers for
 * GregTech #2901 {@code MetaTileEntityWorkbench} (item:144 / Bug 28).
 * <p>
 * Covers C1, C2, C3, C5, C6, C8, C9, H2, H3, H5, H6, H8, H10, M1, M2, M3, M7, M8 without using
 * fastutil or Java Streams.
 */
public final class GtWorkbenchHelper {

    public static final double MAX_INTERACT_DISTANCE_SQ = 64.0D;

    private GtWorkbenchHelper() {
    }

    // =========================================================================
    // C8: Interaction range, dimension, chunk-loaded, and validity check
    // =========================================================================

    public static boolean canPlayerInteractWith(
        final boolean isValid,
        @Nullable final World tileWorld,
        @Nullable final BlockPos pos,
        @Nullable final EntityPlayer player
    ) {
        if (!isValid || tileWorld == null || pos == null || player == null) {
            return false;
        }
        if (player.world != tileWorld) {
            return false;
        }
        if (!tileWorld.isBlockLoaded(pos)) {
            return false;
        }
        final double cx = pos.getX() + 0.5D;
        final double cy = pos.getY() + 0.5D;
        final double cz = pos.getZ() + 0.5D;
        return player.getDistanceSq(cx, cy, cz) <= MAX_INTERACT_DISTANCE_SQ;
    }

    // =========================================================================
    // C9: Deduplicate adjacent IItemHandler instances by reference identity
    // =========================================================================

    public static List<IItemHandler> deduplicateItemHandlers(final List<IItemHandler> rawHandlers) {
        final List<IItemHandler> result = new ArrayList<>();
        if (rawHandlers == null || rawHandlers.isEmpty()) {
            return result;
        }
        final IdentityHashMap<IItemHandler, Boolean> seen = new IdentityHashMap<>();
        for (int i = 0; i < rawHandlers.size(); i++) {
            final IItemHandler handler = rawHandlers.get(i);
            if (handler != null && seen.put(handler, Boolean.TRUE) == null) {
                result.add(handler);
            }
        }
        return result;
    }

    // =========================================================================
    // M7: Complete InventoryCrafting wrapper over an IItemHandlerModifiable
    // =========================================================================

    public static InventoryCrafting createFullCraftingMatrix(final IItemHandlerModifiable handler) {
        return new HandlerInventoryCrafting(handler);
    }

    public static InventoryCrafting createSnapshotCraftingMatrix(final ItemStack[] stacks) {
        final ItemStackHandler copyHandler = new ItemStackHandler(9);
        if (stacks != null) {
            final int limit = Math.min(9, stacks.length);
            for (int i = 0; i < limit; i++) {
                final ItemStack stack = stacks[i];
                if (stack != null && !stack.isEmpty()) {
                    final ItemStack single = stack.copy();
                    single.setCount(1);
                    copyHandler.setStackInSlot(i, single);
                }
            }
        }
        return new HandlerInventoryCrafting(copyHandler);
    }

    private static final class DummyCraftingContainer extends Container {
        @Override
        public boolean canInteractWith(final EntityPlayer playerIn) {
            return false;
        }
    }

    private static final class HandlerInventoryCrafting extends InventoryCrafting {

        private final IItemHandlerModifiable handler;

        private HandlerInventoryCrafting(final IItemHandlerModifiable handler) {
            super(new DummyCraftingContainer(), 3, 3);
            this.handler = handler;
        }

        @Override
        public int getSizeInventory() {
            return Math.min(9, this.handler.getSlots());
        }

        @Override
        public boolean isEmpty() {
            final int slots = getSizeInventory();
            for (int i = 0; i < slots; i++) {
                if (!this.handler.getStackInSlot(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public ItemStack getStackInRowAndColumn(final int row, final int column) {
            if (row < 0 || row >= 3 || column < 0 || column >= 3) {
                return ItemStack.EMPTY;
            }
            return getStackInSlot(row + column * 3);
        }

        @Override
        public ItemStack getStackInSlot(final int index) {
            if (index < 0 || index >= getSizeInventory()) {
                return ItemStack.EMPTY;
            }
            return this.handler.getStackInSlot(index);
        }

        @Override
        public ItemStack removeStackFromSlot(final int index) {
            if (index < 0 || index >= getSizeInventory()) {
                return ItemStack.EMPTY;
            }
            final ItemStack existing = this.handler.getStackInSlot(index);
            if (existing.isEmpty()) {
                return ItemStack.EMPTY;
            }
            this.handler.setStackInSlot(index, ItemStack.EMPTY);
            return existing.copy();
        }

        @Override
        public ItemStack decrStackSize(final int index, final int count) {
            if (count <= 0 || index < 0 || index >= getSizeInventory()) {
                return ItemStack.EMPTY;
            }
            final ItemStack existing = this.handler.getStackInSlot(index);
            if (existing.isEmpty()) {
                return ItemStack.EMPTY;
            }
            if (existing.getCount() <= count) {
                this.handler.setStackInSlot(index, ItemStack.EMPTY);
                return existing.copy();
            }
            final ItemStack copy = existing.copy();
            final ItemStack taken = copy.splitStack(count);
            this.handler.setStackInSlot(index, copy);
            return taken;
        }

        @Override
        public void setInventorySlotContents(final int index, final ItemStack stack) {
            if (index < 0 || index >= getSizeInventory()) {
                return;
            }
            if (stack == null || stack.isEmpty()) {
                this.handler.setStackInSlot(index, ItemStack.EMPTY);
            } else {
                final ItemStack copy = stack.copy();
                copy.setCount(1);
                this.handler.setStackInSlot(index, copy);
            }
        }

        @Override
        public void clear() {
            final int slots = getSizeInventory();
            for (int i = 0; i < slots; i++) {
                this.handler.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    // =========================================================================
    // C1, C2, C6, H2, H5, H6: Atomic NBT-aware recipe planning & execution
    // =========================================================================

    /**
     * Optional hook allowing GregTech-specific toolbelt pre-selection without hard-linking
     * {@code ItemGTToolbelt} into this pure helper.
     */
    @FunctionalInterface
    public interface ToolbeltSlotCallback {
        void beforeCheckSlot(int handlerSlot, ItemStack stack);
    }

    public static final class CraftPlan {
        public final boolean[] slotHasIngredients;
        public final int[] matchedHandlerSlot;
        public final ItemStack[] matchedSingleStacks;
        public final boolean allMatched;
        public final ItemStack computedOutput;

        private CraftPlan(
            final boolean[] slotHasIngredients,
            final int[] matchedHandlerSlot,
            final ItemStack[] matchedSingleStacks,
            final boolean allMatched,
            final ItemStack computedOutput
        ) {
            this.slotHasIngredients = slotHasIngredients;
            this.matchedHandlerSlot = matchedHandlerSlot;
            this.matchedSingleStacks = matchedSingleStacks;
            this.allMatched = allMatched;
            this.computedOutput = computedOutput;
        }
    }

    /**
     * Plans a single craft against live {@code availableHandlers} without mutating the shared
     * {@code ghostMatrix} or any inventory slot.
     * <p>
     * Guarantees:
     * <ul>
     *     <li>Uses NBT-aware {@link StackKey} matching first, then recipe-verified substitution
     *     (always requiring {@code recipe.matches(candidateMatrix, world)}).</li>
     *     <li>Never double-books a handler slot beyond what {@code extractItem(slot, n, true)}
     *     actually yields.</li>
     *     <li>Each grid slot reserves at most ONE handler slot (fixes C2 multi-tool drain).</li>
     *     <li>Always re-reads live slot contents (fixes C1 shift-click stale bucket/cell).</li>
     *     <li>Computes {@code computedOutput} from the actual matched items (fixes H5).</li>
     * </ul>
     */
    public static CraftPlan planCraft(
        @Nullable final IRecipe recipe,
        final InventoryCrafting ghostMatrix,
        @Nullable final World world,
        @Nullable final IItemHandler availableHandlers,
        @Nullable final ToolbeltSlotCallback toolbeltCallback
    ) {
        final boolean[] slotAvailable = new boolean[9];
        final int[] matchedHandlerSlot = new int[9];
        Arrays.fill(matchedHandlerSlot, -1);
        final ItemStack[] matchedSingles = new ItemStack[9];
        Arrays.fill(matchedSingles, ItemStack.EMPTY);

        if (recipe == null || ghostMatrix == null || availableHandlers == null) {
            Arrays.fill(slotAvailable, true);
            return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, false, ItemStack.EMPTY);
        }

        // Snapshot the 9 ghost slots into a clean copy array so we NEVER mutate ghostMatrix.
        final ItemStack[] ghostStacks = new ItemStack[9];
        int nonEmptyCount = 0;
        for (int i = 0; i < 9; i++) {
            final ItemStack stack = ghostMatrix.getStackInSlot(i);
            if (stack == null || stack.isEmpty()) {
                ghostStacks[i] = ItemStack.EMPTY;
                slotAvailable[i] = true;
            } else {
                final ItemStack single = stack.copy();
                single.setCount(1);
                ghostStacks[i] = single;
                nonEmptyCount++;
            }
        }
        if (nonEmptyCount == 0) {
            return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, false, ItemStack.EMPTY);
        }

        final InventoryCrafting ghostCopy = createSnapshotCraftingMatrix(ghostStacks);
        if (!recipe.matches(ghostCopy, world)) {
            return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, false, ItemStack.EMPTY);
        }
        final ItemStack expectedOutput = recipe.getCraftingResult(ghostCopy);

        // Index live non-empty inventory slots by NBT-aware StackKey, preserving slot order.
        final int totalSlots = availableHandlers.getSlots();
        final Map<StackKey, List<Integer>> slotsByKey = new LinkedHashMap<>();
        final ItemStack[] liveStacks = new ItemStack[totalSlots];
        for (int s = 0; s < totalSlots; s++) {
            final ItemStack live = availableHandlers.getStackInSlot(s);
            liveStacks[s] = live;
            if (live != null && !live.isEmpty()) {
                final StackKey key = StackKey.of(live);
                if (key != null) {
                    List<Integer> list = slotsByKey.get(key);
                    if (list == null) {
                        list = new ArrayList<>(4);
                        slotsByKey.put(key, list);
                    }
                    list.add(s);
                }
            }
        }

        // Track how many units we have already reserved from each handler slot during this craft.
        final Map<Integer, Integer> reservedPerSlot = new LinkedHashMap<>();
        final NonNullList<Ingredient> recipeIngredients = recipe.getIngredients();

        // Working copy matrix reflecting actual chosen stacks so multi-slot NBT recipes validate
        // consistently as each slot is assigned.
        final ItemStack[] chosenMatrixStacks = Arrays.copyOf(ghostStacks, 9);

        boolean allMatched = true;
        int compactedIndex = 0;

        for (int gridIndex = 0; gridIndex < 9; gridIndex++) {
            final ItemStack ghost = ghostStacks[gridIndex];
            if (ghost.isEmpty()) {
                slotAvailable[gridIndex] = true;
                continue;
            }
            final int currentCompacted = compactedIndex++;

            // 1. Try exact NBT-aware match first.
            final StackKey ghostKey = StackKey.of(ghost);
            int chosenSlot = -1;
            ItemStack chosenSingle = ItemStack.EMPTY;

            if (ghostKey != null) {
                final List<Integer> exactSlots = slotsByKey.get(ghostKey);
                if (exactSlots != null) {
                    for (int k = 0; k < exactSlots.size(); k++) {
                        final int s = exactSlots.get(k);
                        final ItemStack live = liveStacks[s];
                        if (toolbeltCallback != null) {
                            toolbeltCallback.beforeCheckSlot(s, live);
                        }
                        if (canReserveOne(availableHandlers, s, reservedPerSlot)) {
                            chosenSlot = s;
                            chosenSingle = live.copy();
                            chosenSingle.setCount(1);
                            break;
                        }
                    }
                }
            }

            // 2. If no exact match is available, search for a recipe-verified substitute.
            if (chosenSlot == -1) {
                final Map<StackKey, Boolean> checkedCandidates = new LinkedHashMap<>();
                if (ghostKey != null) {
                    checkedCandidates.put(ghostKey, Boolean.FALSE);
                }

                for (int s = 0; s < totalSlots; s++) {
                    final ItemStack live = liveStacks[s];
                    if (live == null || live.isEmpty()) {
                        continue;
                    }
                    final StackKey candidateKey = StackKey.of(live);
                    if (candidateKey == null) {
                        continue;
                    }
                    final Boolean cachedOk = checkedCandidates.get(candidateKey);
                    if (Boolean.FALSE.equals(cachedOk)) {
                        continue;
                    }
                    if (!canReserveOne(availableHandlers, s, reservedPerSlot)) {
                        continue;
                    }
                    if (toolbeltCallback != null) {
                        toolbeltCallback.beforeCheckSlot(s, live);
                    }

                    boolean validCandidate;
                    if (Boolean.TRUE.equals(cachedOk)) {
                        validCandidate = true;
                    } else {
                        validCandidate = isValidSubstitute(
                            recipe, recipeIngredients, currentCompacted, gridIndex,
                            chosenMatrixStacks, live, expectedOutput, world
                        );
                        checkedCandidates.put(candidateKey, Boolean.valueOf(validCandidate));
                    }

                    if (validCandidate) {
                        chosenSlot = s;
                        chosenSingle = live.copy();
                        chosenSingle.setCount(1);
                        break;
                    }
                }
            }

            if (chosenSlot != -1) {
                slotAvailable[gridIndex] = true;
                matchedHandlerSlot[gridIndex] = chosenSlot;
                matchedSingles[gridIndex] = chosenSingle;
                chosenMatrixStacks[gridIndex] = chosenSingle;
                final Integer prev = reservedPerSlot.get(chosenSlot);
                reservedPerSlot.put(chosenSlot, prev == null ? 1 : prev + 1);
            } else {
                slotAvailable[gridIndex] = false;
                allMatched = false;
            }
        }

        if (!allMatched) {
            return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, false, ItemStack.EMPTY);
        }

        // Verify the final assembled matrix of actual items still matches the recipe and compute
        // the true output stack from the real ingredients (fixes H5).
        final InventoryCrafting actualMatrix = createSnapshotCraftingMatrix(matchedSingles);
        if (!recipe.matches(actualMatrix, world)) {
            return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, false, ItemStack.EMPTY);
        }
        final ItemStack actualOutput = recipe.getCraftingResult(actualMatrix);
        if (actualOutput == null || actualOutput.isEmpty()) {
            return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, false, ItemStack.EMPTY);
        }

        return new CraftPlan(slotAvailable, matchedHandlerSlot, matchedSingles, true, actualOutput.copy());
    }

    private static boolean canReserveOne(
        final IItemHandler handler,
        final int slot,
        final Map<Integer, Integer> reservedPerSlot
    ) {
        final Integer prev = reservedPerSlot.get(slot);
        final int needed = (prev == null ? 0 : prev) + 1;
        final ItemStack simulated = handler.extractItem(slot, needed, true);
        return simulated != null && !simulated.isEmpty() && simulated.getCount() >= needed;
    }

    private static boolean isValidSubstitute(
        final IRecipe recipe,
        final NonNullList<Ingredient> ingredients,
        final int compactedIndex,
        final int gridIndex,
        final ItemStack[] currentMatrixStacks,
        final ItemStack candidate,
        final ItemStack expectedOutput,
        @Nullable final World world
    ) {
        // Quick ingredient pre-filter when ingredients list is populated.
        if (ingredients != null && !ingredients.isEmpty()) {
            boolean anyIngredientMatches = false;
            if (compactedIndex >= 0 && compactedIndex < ingredients.size()) {
                final Ingredient direct = ingredients.get(compactedIndex);
                if (direct != null && direct.apply(candidate)) {
                    anyIngredientMatches = true;
                }
            }
            if (!anyIngredientMatches) {
                for (int i = 0; i < ingredients.size(); i++) {
                    final Ingredient ing = ingredients.get(i);
                    if (ing != null && ing != Ingredient.EMPTY && ing.apply(candidate)) {
                        anyIngredientMatches = true;
                        break;
                    }
                }
            }
            if (!anyIngredientMatches) {
                return false;
            }
        }

        // Always verify full recipe.matches() on a clean copy matrix (never mutating shared grid,
        // and never skipping matches() for ShapedOreEnergyTransferRecipe — fixes H6).
        final ItemStack[] trial = Arrays.copyOf(currentMatrixStacks, 9);
        final ItemStack single = candidate.copy();
        single.setCount(1);
        trial[gridIndex] = single;
        final InventoryCrafting trialMatrix = createSnapshotCraftingMatrix(trial);
        if (!recipe.matches(trialMatrix, world)) {
            return false;
        }
        final ItemStack newResult = recipe.getCraftingResult(trialMatrix);
        if (newResult == null || newResult.isEmpty()) {
            return false;
        }
        if (expectedOutput != null && !expectedOutput.isEmpty()) {
            // Allow same item+meta when NBT varies (e.g. energy transfer / repair), otherwise require exact match.
            if (newResult.getItem() != expectedOutput.getItem()
                || newResult.getMetadata() != expectedOutput.getMetadata()
                || newResult.getCount() != expectedOutput.getCount()) {
                return false;
            }
            if (ItemStack.areItemStacksEqual(newResult, expectedOutput)) {
                return true;
            }
            // Different NBT on same output item/meta/count is only valid for dynamic/energy-transfer recipes.
            return recipe.isDynamic()
                || recipe.getClass().getName().endsWith("ShapedOreEnergyTransferRecipe")
                || recipe.getClass().getName().endsWith("FluidReplaceRecipe")
                || recipe.getClass().getName().endsWith("ToolHeadReplaceRecipe");
        }
        return true;
    }

    /**
     * Executes a single atomic craft: plans against live slots, extracts exact required counts via
     * {@code extractItem(..., false)}, computes {@code recipe.getRemainingItems(actualMatrix)},
     * and returns every non-empty remainder safely without voiding.
     *
     * @return the crafted output stack, or {@link ItemStack#EMPTY} if crafting could not proceed.
     */
    public static ItemStack executeCraft(
        @Nullable final IRecipe recipe,
        final InventoryCrafting ghostMatrix,
        @Nullable final World world,
        @Nullable final IItemHandler availableHandlers,
        @Nullable final EntityPlayer player,
        @Nullable final ToolbeltSlotCallback toolbeltCallback
    ) {
        final CraftPlan plan = planCraft(recipe, ghostMatrix, world, availableHandlers, toolbeltCallback);
        if (!plan.allMatched || plan.computedOutput.isEmpty()) {
            return ItemStack.EMPTY;
        }

        // Build actual matrix with the real extracted/matched 1-count items and compute remainders
        // using ForgeHooks.setCraftingPlayer(player) so tools/containers see the crafting player.
        final InventoryCrafting actualMatrix = createSnapshotCraftingMatrix(plan.matchedSingleStacks);

        // Compute remaining items via IRecipe.getRemainingItems (respects GTShapedOreRecipe.isClearing,
        // FluidReplaceRecipe, GT tool durability, fluid buckets/cells/drums, and modded containers — C6).
        final NonNullList<ItemStack> remainingItems;
        final EntityPlayer previousPlayer = ForgeHooks.getCraftingPlayer();
        ForgeHooks.setCraftingPlayer(player);
        try {
            remainingItems = recipe.getRemainingItems(actualMatrix);
        } finally {
            ForgeHooks.setCraftingPlayer(previousPlayer);
        }

        // Consume each matched grid slot's item via extractItem(slot, 1, false) — never mutating
        // live ItemStacks from getStackInSlot(), and NEVER touching unreserved slots (fixes C1, C2, C6).
        final List<ItemStack> overflowRemainders = new ArrayList<>();
        for (int gridIndex = 0; gridIndex < 9; gridIndex++) {
            final int handlerSlot = plan.matchedHandlerSlot[gridIndex];
            if (handlerSlot < 0) {
                continue;
            }
            availableHandlers.extractItem(handlerSlot, 1, false);

            final ItemStack rem = (remainingItems != null && gridIndex < remainingItems.size())
                ? remainingItems.get(gridIndex)
                : ItemStack.EMPTY;
            if (rem != null && !rem.isEmpty()) {
                ItemStack leftover = rem.copy();
                // 1. Prefer returning container/damaged tool straight back into its originating slot.
                leftover = availableHandlers.insertItem(handlerSlot, leftover, false);
                if (!leftover.isEmpty()) {
                    overflowRemainders.add(leftover);
                }
            }
        }

        // 2. Return any remaining container items (e.g. from stacked buckets/cells or filtered slots)
        // to availableHandlers -> player inventory -> drop at player's feet. NEVER void! (Fixes C6.)
        for (int i = 0; i < overflowRemainders.size(); i++) {
            ItemStack leftover = overflowRemainders.get(i);
            if (leftover.isEmpty()) {
                continue;
            }
            leftover = ItemHandlerHelper.insertItemStacked(availableHandlers, leftover, false);
            if (!leftover.isEmpty() && player != null) {
                if (!player.inventory.addItemStackToInventory(leftover) && !leftover.isEmpty()) {
                    player.dropItem(leftover, false);
                }
            }
        }

        return plan.computedOutput.copy();
    }

    // =========================================================================
    // C3, C5, H8, H10, M1, M2, M3, M8: Output slot cursor & shift-click helpers
    // =========================================================================

    /**
     * Only left-click (0) and right-click (1) should trigger crafting; middle-click and extra
     * buttons are ignored (M2).
     */
    public static boolean isCraftMouseButtonAllowed(final int mouseButton) {
        return mouseButton == 0 || mouseButton == 1;
    }

    /**
     * Fixes M8: empty output can never be taken, even when the player cursor is empty.
     */
    public static boolean canTakeOutputToCursor(final ItemStack cursorStack, final ItemStack outputStack) {
        if (outputStack == null || outputStack.isEmpty()) {
            return false;
        }
        if (cursorStack == null || cursorStack.isEmpty()) {
            return true;
        }
        if (!ItemHandlerHelper.canItemStacksStack(cursorStack, outputStack)) {
            return false;
        }
        return cursorStack.getCount() + outputStack.getCount() <= outputStack.getMaxStackSize();
    }

    /**
     * Fixes M1 off-by-one (`<=` instead of `<`) and uses exact NBT-aware stacking.
     */
    public static boolean canStackAdditionalOutput(final ItemStack accumulated, final ItemStack additional) {
        if (accumulated == null || accumulated.isEmpty() || additional == null || additional.isEmpty()) {
            return false;
        }
        if (!ItemHandlerHelper.canItemStacksStack(accumulated, additional)) {
            return false;
        }
        return accumulated.getCount() + additional.getCount() <= additional.getMaxStackSize();
    }

    /**
     * Fixes C3: immediately updates {@code player.inventory.setItemStack(newCursor)} on the server
     * and pushes an authoritative {@link SPacketSetSlot} (-1, -1, newCursor) to {@link EntityPlayerMP}
     * so rapid clicks within 1 RTT never read a stale cursor or consume ingredients without output.
     */
    public static ItemStack applyServerCursorResult(final EntityPlayer player, final ItemStack craftedOutput) {
        final ItemStack currentCursor = player.inventory.getItemStack();
        final ItemStack newCursor;
        if (currentCursor.isEmpty()) {
            newCursor = craftedOutput.copy();
        } else {
            newCursor = currentCursor.copy();
            newCursor.grow(craftedOutput.getCount());
        }
        player.inventory.setItemStack(newCursor);
        if (player instanceof EntityPlayerMP mp && mp.connection != null) {
            mp.connection.sendPacket(new SPacketSetSlot(-1, -1, newCursor.copy()));
        }
        return newCursor;
    }

    /**
     * Fixes H10: prioritizes player-inventory slots first so shift-clicking crafted output places
     * items into the player's inventory before internal/tool/connected workbench slots.
     */
    public static <S extends Slot> List<S> orderShiftClickSlotsPlayerFirst(
        final List<S> originalSlots,
        final PlayerSlotPredicate<S> isPlayerSlot
    ) {
        final List<S> playerSlots = new ArrayList<>();
        final List<S> otherSlots = new ArrayList<>();
        if (originalSlots != null) {
            for (int i = 0; i < originalSlots.size(); i++) {
                final S slot = originalSlots.get(i);
                if (slot == null) {
                    continue;
                }
                if (isPlayerSlot.test(slot)) {
                    playerSlots.add(slot);
                } else {
                    otherSlots.add(slot);
                }
            }
        }
        playerSlots.addAll(otherSlots);
        return playerSlots;
    }

    @FunctionalInterface
    public interface PlayerSlotPredicate<S extends Slot> {
        boolean test(S slot);
    }

    /**
     * Fixes C5 & H8: simulates whether the ENTIRE {@code stack} can fit across the given slots,
     * respecting {@code Math.min(slot.getSlotStackLimit(), stack.getMaxStackSize())} on every slot.
     * <p>
     * Never invokes {@code net.minecraft.inventory.Slot.isEnabled()} ({@code func_111238_b}), which
     * is {@code @SideOnly(Side.CLIENT)} and stripped on dedicated servers.
     */
    public static boolean canFitEntireStack(final List<? extends Slot> slots, final ItemStack stack) {
        return canFitEntireStack(slots, stack, null);
    }

    /**
     * Fixes C5 & H8: simulates whether the ENTIRE {@code stack} can fit across the given slots,
     * checking optional {@code isSlotEnabled} (e.g. {@code GtWorkbenchRuntimeBridge::isSlotEnabled}
     * via {@code ModularSlot.func_111238_b()}) without ever referencing client-only
     * {@code net.minecraft.inventory.Slot.isEnabled()}.
     */
    public static <S extends Slot> boolean canFitEntireStack(
        final List<S> slots,
        final ItemStack stack,
        @Nullable final Predicate<? super S> isSlotEnabled
    ) {
        if (slots == null || stack == null || stack.isEmpty()) {
            return false;
        }
        int remaining = stack.getCount();
        final int itemMax = stack.getMaxStackSize();

        // Pass 1: partial matching stacks
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            final S slot = slots.get(i);
            if (slot == null || (isSlotEnabled != null && !isSlotEnabled.test(slot)) || !slot.isItemValid(stack)) {
                continue;
            }
            final ItemStack existing = slot.getStack();
            if (!existing.isEmpty() && ItemHandlerHelper.canItemStacksStack(stack, existing)) {
                final int limit = Math.min(slot.getSlotStackLimit(), itemMax);
                final int free = limit - existing.getCount();
                if (free > 0) {
                    remaining -= free;
                }
            }
        }

        // Pass 2: empty slots
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            final S slot = slots.get(i);
            if (slot == null || (isSlotEnabled != null && !isSlotEnabled.test(slot)) || !slot.isItemValid(stack)) {
                continue;
            }
            if (slot.getStack().isEmpty()) {
                final int limit = Math.min(slot.getSlotStackLimit(), itemMax);
                if (limit > 0) {
                    remaining -= limit;
                }
            }
        }

        return remaining <= 0;
    }

    /**
     * Fixes C5 & H8: inserts {@code fromStack} into {@code slots} respecting
     * {@code Math.min(slot.getSlotStackLimit(), fromStack.getMaxStackSize())}, and if any
     * unexpected remainder still exists, gives it to {@code player} or drops it at their feet so
     * crafted items are NEVER voided.
     *
     * @return {@code true} if the entire stack was inserted into {@code slots}.
     */
    public static boolean insertStackIntoSlots(
        final List<? extends Slot> slots,
        final ItemStack fromStack,
        @Nullable final EntityPlayer player
    ) {
        return insertStackIntoSlots(slots, fromStack, player, null);
    }

    /**
     * Fixes C5 & H8: inserts {@code fromStack} into enabled {@code slots} respecting
     * {@code Math.min(slot.getSlotStackLimit(), fromStack.getMaxStackSize())} without ever
     * invoking client-only {@code net.minecraft.inventory.Slot.isEnabled()}.
     *
     * @return {@code true} if the entire stack was inserted into {@code slots}.
     */
    public static <S extends Slot> boolean insertStackIntoSlots(
        final List<S> slots,
        final ItemStack fromStack,
        @Nullable final EntityPlayer player,
        @Nullable final Predicate<? super S> isSlotEnabled
    ) {
        if (fromStack == null || fromStack.isEmpty()) {
            return true;
        }
        final int itemMax = fromStack.getMaxStackSize();
        final List<S> emptySlots = new ArrayList<>();

        if (slots != null) {
            // Pass 1: merge into existing matching stacks
            for (int i = 0; i < slots.size() && !fromStack.isEmpty(); i++) {
                final S slot = slots.get(i);
                if (slot == null || (isSlotEnabled != null && !isSlotEnabled.test(slot)) || !slot.isItemValid(fromStack)) {
                    continue;
                }
                final ItemStack existing = slot.getStack();
                if (existing.isEmpty()) {
                    emptySlots.add(slot);
                    continue;
                }
                if (ItemHandlerHelper.canItemStacksStack(fromStack, existing)) {
                    final int limit = Math.min(slot.getSlotStackLimit(), itemMax);
                    final int free = limit - existing.getCount();
                    if (free > 0) {
                        final int toMove = Math.min(free, fromStack.getCount());
                        final ItemStack updated = existing.copy();
                        updated.grow(toMove);
                        fromStack.shrink(toMove);
                        slot.putStack(updated);
                    }
                }
            }

            // Pass 2: place into empty slots using Math.min (fixes H8 Math.max bug!)
            for (int i = 0; i < emptySlots.size() && !fromStack.isEmpty(); i++) {
                final S slot = emptySlots.get(i);
                final int limit = Math.min(slot.getSlotStackLimit(), itemMax);
                if (limit <= 0) {
                    continue;
                }
                final int toMove = Math.min(limit, fromStack.getCount());
                final ItemStack placed = fromStack.splitStack(toMove);
                slot.putStack(placed);
            }
        }

        if (fromStack.isEmpty()) {
            return true;
        }

        // Safety net: never void crafted items even if a slot rejected mid-transfer.
        if (player != null) {
            final ItemStack leftover = fromStack.copy();
            fromStack.setCount(0);
            if (!player.inventory.addItemStackToInventory(leftover) && !leftover.isEmpty()) {
                player.dropItem(leftover, false);
            }
        }
        return false;
    }

    // =========================================================================
    // Item 147: Decoupled client-synced ingredient availability tracker
    // =========================================================================

    /**
     * Tracks the exact 9-slot {@code hasIngredients} state last transmitted to a Crafting Station
     * viewer so server-side availability refreshes (e.g. immediately after crafting in
     * {@code appcompat$performRecipeAndGetOutput} or {@code attemptMatchRecipe}) never silently
     * swallow {@code UPDATE_INGREDIENTS} / {@code RESET_INGREDIENTS} deltas before
     * {@code detectAndSendChanges} runs (item:147).
     * <p>
     * Uses only primitive arrays — zero fastutil, zero Java Streams, zero client-only types.
     */
    public static final class AvailabilitySyncTracker {
        public static final int GRID_SIZE = 9;

        private final boolean[] lastSynced = new boolean[GRID_SIZE];
        private boolean hasSyncedOnce;

        public AvailabilitySyncTracker() {
            Arrays.fill(this.lastSynced, true);
        }

        /**
         * Collects every present slot whose live availability differs from the last value
         * committed as sent to the client (or every present slot when {@code forceAll} is true or
         * no snapshot has been sent yet). Does NOT mutate {@link #lastSynced}; callers must invoke
         * {@link #commitDelta(int[], boolean[], int)} only after actually queueing the packet.
         *
         * @return number of entries written into {@code outIndices} / {@code outValues} (0..9).
         */
        public int collectDelta(
            final boolean[] liveAvailability,
            final boolean[] presentMask,
            final boolean forceAll,
            final int[] outIndices,
            final boolean[] outValues
        ) {
            if (liveAvailability == null || presentMask == null || outIndices == null || outValues == null) {
                return 0;
            }
            final int limit = Math.min(
                GRID_SIZE,
                Math.min(
                    liveAvailability.length,
                    Math.min(presentMask.length, Math.min(outIndices.length, outValues.length))
                )
            );
            final boolean sendAll = forceAll || !this.hasSyncedOnce;
            int count = 0;
            for (int i = 0; i < limit; i++) {
                if (!presentMask[i]) {
                    continue;
                }
                final boolean nowHas = liveAvailability[i];
                if (sendAll || this.lastSynced[i] != nowHas) {
                    outIndices[count] = i;
                    outValues[count] = nowHas;
                    count++;
                }
            }
            return count;
        }

        /**
         * Records a transmitted {@code UPDATE_INGREDIENTS} batch as the client's current state.
         */
        public void commitDelta(final int[] indices, final boolean[] values, final int count) {
            if (indices == null || values == null || count <= 0) {
                return;
            }
            final int limit = Math.min(count, Math.min(indices.length, values.length));
            for (int k = 0; k < limit; k++) {
                final int idx = indices[k];
                if (idx >= 0 && idx < GRID_SIZE) {
                    this.lastSynced[idx] = values[k];
                }
            }
            this.hasSyncedOnce = true;
        }

        /**
         * Returns whether a {@code RESET_INGREDIENTS} packet should be sent when no valid recipe is
         * active (either forced on init, never synced yet, or at least one slot was last synced as
         * missing/{@code false}).
         */
        public boolean shouldSendReset(final boolean forceAll) {
            if (forceAll || !this.hasSyncedOnce) {
                return true;
            }
            for (int i = 0; i < GRID_SIZE; i++) {
                if (!this.lastSynced[i]) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Records a transmitted {@code RESET_INGREDIENTS} packet (all 9 slots reset to {@code true}).
         */
        public void markResetSynced() {
            Arrays.fill(this.lastSynced, true);
            this.hasSyncedOnce = true;
        }

        /**
         * Package-visible / test snapshot of the last synced value for a slot.
         */
        public boolean getLastSynced(final int slotIndex) {
            return slotIndex >= 0 && slotIndex < GRID_SIZE && this.lastSynced[slotIndex];
        }

        public boolean hasSyncedOnce() {
            return this.hasSyncedOnce;
        }
    }
}
