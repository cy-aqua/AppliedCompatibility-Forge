package github.formlessdragon.appcompat.bridge.gttooltransfer;

import ae2.api.config.FuzzyMode;
import ae2.api.implementations.items.WirelessTerminalApi;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import ae2.core.network.serverbound.RecipeTransferPacket;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Dual-side server helper for expanding GregTech multi-material tool candidate lists inside AE2
 * Supergiant's {@link RecipeTransferPacket} (item:143).
 * <p>
 * References zero client-only or JEI/HEI classes and is only loaded when both AE2 and GregTech
 * are present.
 */
public final class GtToolRecipeTransferServerHelper {

    private GtToolRecipeTransferServerHelper() {
    }

    public static boolean isGtToolItem(@Nullable final Item item) {
        return GtToolRecipeTransferPolicy.isGtToolItem(item);
    }

    public static List<RecipeTransferPacket.Input> expandServerInputs(
        final List<RecipeTransferPacket.Input> inputs,
        @Nullable final Container container,
        @Nullable final EntityPlayerMP player) {
        if (inputs == null || inputs.isEmpty() || container == null || player == null) {
            return inputs;
        }

        List<RecipeTransferPacket.Input> expandedInputs = null;
        boolean wirelessResolved = false;
        int terminalSlot = -1;
        KeyCounter cachedNetwork = null;

        for (int i = 0, size = inputs.size(); i < size; i++) {
            final RecipeTransferPacket.Input input = inputs.get(i);
            final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session =
                GtToolRecipeTransferPolicy.begin(
                    input.candidates(), AEItemKey::getItem, GtToolRecipeTransferServerHelper::isGtToolItem);
            if (session == null || session.isFull()) {
                if (expandedInputs != null) {
                    expandedInputs.add(input);
                }
                continue;
            }

            if (!wirelessResolved) {
                wirelessResolved = true;
                final WirelessTerminalApi.TerminalContext wireless =
                    WirelessTerminalApi.findUsableWirelessTermOfPlayer(player, ignored -> true);
                if (wireless != null) {
                    final Integer locatorSlot = wireless.locator().getPlayerInventorySlot();
                    if (locatorSlot != null) {
                        terminalSlot = locatorSlot.intValue();
                    }
                    if (wireless.node() != null && wireless.node().isActive()
                        && wireless.host().getLinkStatus().connected()) {
                        cachedNetwork = wireless.node().grid().getStorageService().getCachedInventory();
                    }
                }
            }

            // 1. Existing tool already sitting in the target slot.
            final Slot targetSlot = findSlot(container, input.targetSlot());
            if (targetSlot != null) {
                offerStack(session, targetSlot.getStack());
            }

            // 2. Player main inventory (excluding the active wireless terminal slot).
            if (player.inventory != null && !session.isFull()) {
                final List<ItemStack> mainInventory = player.inventory.mainInventory;
                for (int invSlot = 0, invSize = mainInventory.size(); invSlot < invSize && !session.isFull(); invSlot++) {
                    if (invSlot == terminalSlot) {
                        continue;
                    }
                    offerStack(session, mainInventory.get(invSlot));
                }
            }

            // 3. Active wireless ME storage via FuzzyMode.IGNORE_ALL.
            if (cachedNetwork != null && !session.isFull()) {
                expandFromKeyCounter(session, input.candidates(), cachedNetwork);
            }

            if (session.hasAdded()) {
                if (expandedInputs == null) {
                    expandedInputs = new ArrayList<>(size);
                    for (int j = 0; j < i; j++) {
                        expandedInputs.add(inputs.get(j));
                    }
                }
                expandedInputs.add(new RecipeTransferPacket.Input(
                    input.targetSlot(), input.amount(), session.finish()));
            } else if (expandedInputs != null) {
                expandedInputs.add(input);
            }
        }

        return expandedInputs != null ? expandedInputs : inputs;
    }

    public static void expandFromKeyCounter(
        final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session,
        final List<AEItemKey> originalCandidates,
        @Nullable final KeyCounter storage) {
        if (storage == null || session.isFull()) {
            return;
        }
        final List<Item> queriedToolItems = new ArrayList<>(session.toolItems().size());
        for (int i = 0, size = originalCandidates.size(); i < size && !session.isFull(); i++) {
            final AEItemKey candidate = originalCandidates.get(i);
            if (candidate == null) {
                continue;
            }
            final Item item = candidate.getItem();
            if (!session.matchesToolItem(item) || GtToolRecipeTransferPolicy.containsIdentity(queriedToolItems, item)) {
                continue;
            }
            queriedToolItems.add(item);
            storage.forEachFuzzy(candidate, FuzzyMode.IGNORE_ALL, (foundKey, storedAmount) -> {
                if (!session.isFull() && storedAmount > 0 && foundKey instanceof AEItemKey) {
                    session.offer((AEItemKey) foundKey);
                }
            });
        }
    }

    private static void offerStack(final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session,
                                   @Nullable final ItemStack stack) {
        if (stack == null || stack.isEmpty() || !session.matchesToolItem(stack.getItem())) {
            return;
        }
        final AEItemKey key = AEItemKey.of(stack);
        if (key != null) {
            session.offer(key);
        }
    }

    @Nullable
    private static Slot findSlot(final Container container, final int slotNumber) {
        if (container.inventorySlots == null) {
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
}
