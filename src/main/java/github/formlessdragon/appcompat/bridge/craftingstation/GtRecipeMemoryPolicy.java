package github.formlessdragon.appcompat.bridge.craftingstation;

import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.StackKey;
import net.minecraft.item.ItemStack;

/**
 * Pure-Java state-machine policy for GregTech #2901 {@code CraftingRecipeMemory} (item:144 / Bug 28).
 * <p>
 * Fixes:
 * <ul>
 *     <li><b>H2:</b> Exact NBT-aware output matching via {@link StackKey} instead of NBT-blind
 *     item+meta comparison.</li>
 *     <li><b>H7:</b> Locked slots (including slot 0) are never evicted, displaced, or deleted when
 *     inserting or promoting an unlocked recipe; all-locked memory returns {@code -1} safely.</li>
 *     <li><b>M6:</b> Bounds checking for slot indices from NBT or network packets.</li>
 * </ul>
 */
public final class GtRecipeMemoryPolicy {

    private GtRecipeMemoryPolicy() {
    }

    /**
     * Minimal slot abstraction so both production {@code MemorizedRecipe} entries and offline
     * JUnit test doubles can share the exact same slot-placement algorithm.
     */
    public interface MemoryEntry {
        ItemStack getResultStack();

        boolean isLocked();

        int getIndex();

        void setIndex(int index);
    }

    public static boolean isValidSlot(final int slot, final int capacity) {
        return slot >= 0 && slot < capacity;
    }

    /**
     * Finds an existing matching entry (using NBT-aware {@link StackKey}) or allocates/shifts an
     * unlocked slot without ever moving or deleting any locked slot.
     *
     * @param slots   backing slot array (mutated in-place)
     * @param output  crafted result stack
     * @param factory creates a fresh entry initialized for the chosen slot index
     * @param <T>     concrete entry type
     * @return the slot index holding the matched/created entry, or {@code -1} if output is empty
     *         or all slots are locked
     */
    public static <T extends MemoryEntry> int findOrAllocateSlot(
        final T[] slots,
        final ItemStack output,
        final EntryFactory<T> factory
    ) {
        if (slots == null || slots.length == 0 || output == null || output.isEmpty()) {
            return -1;
        }
        final StackKey targetKey = StackKey.of(output);
        if (targetKey == null) {
            return -1;
        }

        // 1. Check for an existing NBT-exact match.
        int existingIndex = -1;
        for (int i = 0; i < slots.length; i++) {
            final T entry = slots[i];
            if (entry != null && StackKey.matches(entry.getResultStack(), output)) {
                existingIndex = i;
                break;
            }
        }

        // Find the first slot that is either empty or holds an unlocked entry.
        final int firstUnlocked = findFirstUnlockedSlot(slots);

        if (existingIndex != -1) {
            final T existing = slots[existingIndex];
            // Locked entries stay pinned; already-front unlocked entries stay put.
            if (existing.isLocked() || firstUnlocked == -1 || existingIndex <= firstUnlocked) {
                existing.setIndex(existingIndex);
                return existingIndex;
            }
            // Promote unlocked existing entry to firstUnlocked by shifting ONLY unlocked entries
            // in [firstUnlocked, existingIndex - 1] rightwards, leaving locked slots untouched.
            slots[existingIndex] = null;
            shiftUnlockedRightUntil(slots, firstUnlocked, existingIndex);
            existing.setIndex(firstUnlocked);
            slots[firstUnlocked] = existing;
            return firstUnlocked;
        }

        // 2. New recipe: if every slot is locked, do nothing (never delete a locked entry!).
        if (firstUnlocked == -1) {
            return -1;
        }

        // If firstUnlocked is occupied by an unlocked entry, shift unlocked entries right across
        // the array (skipping locked slots; the last unlocked entry falls off if full).
        if (slots[firstUnlocked] != null) {
            shiftUnlockedRightToEnd(slots, firstUnlocked);
        }

        final T created = factory.create(firstUnlocked, output);
        created.setIndex(firstUnlocked);
        slots[firstUnlocked] = created;
        return firstUnlocked;
    }

    /**
     * Finds the lowest index that is either {@code null} or unlocked, or {@code -1} if all locked.
     */
    public static <T extends MemoryEntry> int findFirstUnlockedSlot(final T[] slots) {
        if (slots == null) {
            return -1;
        }
        for (int i = 0; i < slots.length; i++) {
            final T entry = slots[i];
            if (entry == null || !entry.isLocked()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Shifts unlocked entries in {@code [startIndex, holeIndex - 1]} rightward so that
     * {@code startIndex} becomes vacant and {@code holeIndex} (which is already null) absorbs the
     * last shifted entry. Locked slots in between are never moved or overwritten.
     */
    private static <T extends MemoryEntry> void shiftUnlockedRightUntil(
        final T[] slots,
        final int startIndex,
        final int holeIndex
    ) {
        T carry = slots[startIndex];
        slots[startIndex] = null;
        if (carry == null) {
            return;
        }
        for (int i = startIndex + 1; i <= holeIndex; i++) {
            final T current = slots[i];
            if (current != null && current.isLocked()) {
                continue;
            }
            carry.setIndex(i);
            slots[i] = carry;
            if (current == null || i == holeIndex) {
                return;
            }
            carry = current;
        }
    }

    /**
     * Shifts unlocked entries starting at {@code startIndex} rightward to make {@code startIndex}
     * vacant, skipping over any locked slots. If no empty slot exists after {@code startIndex},
     * only the trailing unlocked entry is evicted; locked entries are never touched.
     */
    public static <T extends MemoryEntry> void shiftUnlockedRightToEnd(final T[] slots, final int startIndex) {
        if (slots == null || !isValidSlot(startIndex, slots.length)) {
            return;
        }
        final T head = slots[startIndex];
        if (head == null || head.isLocked()) {
            return;
        }
        T carry = head;
        slots[startIndex] = null;
        for (int i = startIndex + 1; i < slots.length; i++) {
            final T current = slots[i];
            if (current != null && current.isLocked()) {
                continue;
            }
            carry.setIndex(i);
            slots[i] = carry;
            if (current == null) {
                return;
            }
            carry = current;
        }
    }

    @FunctionalInterface
    public interface EntryFactory<T extends MemoryEntry> {
        T create(int slotIndex, ItemStack output);
    }
}
