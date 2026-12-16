package github.formlessdragon.appcompat.bridge.gttooltransfer;

import ae2.api.implementations.items.WirelessTerminalApi;
import ae2.api.stacks.AEItemKey;
import ae2.container.AEBaseContainer;
import ae2.container.me.common.ContainerMEStorage;
import ae2.container.me.common.GridInventoryEntry;
import ae2.container.me.common.IClientRepo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * Client-side GregTech tool candidate expansion helper for AE2 Supergiant's
 * {@code StandardRecipeTransferHandler} (item:143).
 * <p>
 * Only referenced by the client-only mixin {@code MixinStandardRecipeTransferHandler} when AE2,
 * JEI/HEI, and GregTech are all loaded on the physical client.
 */
public final class GtToolRecipeTransferClientHelper {

    private GtToolRecipeTransferClientHelper() {
    }

    public static boolean isGtToolItem(@Nullable final Item item) {
        return GtToolRecipeTransferPolicy.isGtToolItem(item);
    }

    public static boolean hasGtToolCandidate(@Nullable final List<AEItemKey> candidates) {
        return GtToolRecipeTransferPolicy.hasToolCandidate(
            candidates, AEItemKey::getItem, GtToolRecipeTransferClientHelper::isGtToolItem);
    }

    public static List<AEItemKey> expandClientCandidates(final Container container,
                                                         final EntityPlayer player,
                                                         @Nullable final List<Slot> recipeSlots,
                                                         final int targetSlot,
                                                         final List<AEItemKey> candidates) {
        final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session =
            GtToolRecipeTransferPolicy.begin(
                candidates, AEItemKey::getItem, GtToolRecipeTransferClientHelper::isGtToolItem);
        if (session == null || session.isFull()) {
            return candidates;
        }

        // 1. Target crafting slot (matches existing tool already sitting in the target slot).
        final Slot slot = findSlot(container, targetSlot);
        if (slot != null) {
            offerStack(session, slot.getStack());
        }

        // 2. Other crafting slots in the same container (e.g. tool moving from another grid slot).
        if (recipeSlots != null && !session.isFull()) {
            for (int i = 0, size = recipeSlots.size(); i < size && !session.isFull(); i++) {
                final Slot recipeSlot = recipeSlots.get(i);
                if (recipeSlot != null && recipeSlot.slotNumber != targetSlot) {
                    offerStack(session, recipeSlot.getStack());
                }
            }
        }

        // 3. Player main inventory (matching StandardRecipeTransferHandler.localAvailability rules).
        if (player != null && player.inventory != null && !session.isFull()) {
            final AEBaseContainer aeContainer = container instanceof AEBaseContainer ? (AEBaseContainer) container : null;
            final List<ItemStack> mainInventory = player.inventory.mainInventory;
            for (int i = 0, size = mainInventory.size(); i < size && !session.isFull(); i++) {
                if (aeContainer != null && aeContainer.isPlayerInventorySlotLocked(i)) {
                    continue;
                }
                final ItemStack stack = mainInventory.get(i);
                if (stack == null || stack.isEmpty() || !session.matchesToolItem(stack.getItem())) {
                    continue;
                }
                if (WirelessTerminalApi.ofStack(stack) != null) {
                    continue;
                }
                offerKey(session, AEItemKey.of(stack));
            }
        }

        // 4. Open ME client repo if the container exposes one.
        if (container instanceof ContainerMEStorage && !session.isFull()) {
            final IClientRepo repo = ((ContainerMEStorage) container).getClientRepo();
            if (repo != null) {
                expandFromClientRepo(session, repo);
            }
        }

        return session.finish();
    }

    static void expandFromClientRepo(final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session,
                                     final IClientRepo repo) {
        if (session.isFull()) {
            return;
        }
        final ToolItemIngredient ingredient = new ToolItemIngredient(session.toolItems());
        final Collection<GridInventoryEntry> entries = repo.getByIngredient(ingredient);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        for (final GridInventoryEntry entry : entries) {
            if (session.isFull()) {
                break;
            }
            if (entry == null || (entry.storedAmount() <= 0 && !entry.craftable())) {
                continue;
            }
            if (entry.what() instanceof AEItemKey) {
                session.offer((AEItemKey) entry.what());
            }
        }
    }

    private static void offerStack(final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session,
                                   @Nullable final ItemStack stack) {
        if (stack == null || stack.isEmpty() || !session.matchesToolItem(stack.getItem())) {
            return;
        }
        offerKey(session, AEItemKey.of(stack));
    }

    private static void offerKey(final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session,
                                 @Nullable final AEItemKey key) {
        if (key != null) {
            session.offer(key);
        }
    }

    @Nullable
    private static Slot findSlot(@Nullable final Container container, final int slotNumber) {
        if (container == null || container.inventorySlots == null) {
            return null;
        }
        final List<Slot> slots = container.inventorySlots;
        for (int i = 0, size = slots.size(); i < size; i++) {
            final Slot slot = slots.get(i);
            if (slot != null && slot.slotNumber == slotNumber) {
                return slot;
            }
        }
        return null;
    }

    /**
     * Lightweight {@link Ingredient} matching any metadata/NBT variant of the given GT tool items
     * while avoiding {@code WILDCARD_VALUE} creative-tab sub-item expansion in {@link Ingredient}'s constructor.
     */
    static final class ToolItemIngredient extends Ingredient {

        private final List<Item> toolItems;

        ToolItemIngredient(final List<Item> toolItems) {
            super(toPlaceholderStacks(toolItems));
            this.toolItems = toolItems;
        }

        private static ItemStack[] toPlaceholderStacks(final List<Item> toolItems) {
            final ItemStack[] stacks = new ItemStack[toolItems.size()];
            for (int i = 0; i < toolItems.size(); i++) {
                stacks[i] = new ItemStack(toolItems.get(i), 1, 0);
            }
            return stacks;
        }

        @Override
        public boolean apply(@Nullable final ItemStack stack) {
            return stack != null && !stack.isEmpty()
                && GtToolRecipeTransferPolicy.containsIdentity(this.toolItems, stack.getItem());
        }
    }
}
