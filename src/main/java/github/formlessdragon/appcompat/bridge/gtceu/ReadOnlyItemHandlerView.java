package github.formlessdragon.appcompat.bridge.gtceu;

import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

import javax.annotation.Nonnull;
import java.util.Objects;

/**
 * Strictly read-only {@link IItemHandlerModifiable} wrapper for exposing a master hatch's
 * {@code patternInventory}, {@code manualInventory}, or {@code circuitInventory} safely in mirror
 * or inspection UIs.
 * <p>
 * Every mutating operation is intercepted without touching the delegate:
 * <ul>
 *     <li>{@link #insertItem} always returns the passed stack unchanged</li>
 *     <li>{@link #extractItem} always returns {@link ItemStack#EMPTY}</li>
 *     <li>{@link #isItemValid} always returns {@code false}</li>
 *     <li>{@link #setStackInSlot} is a no-op</li>
 *     <li>{@link #getStackInSlot} returns a defensive copy so callers cannot mutate backing stacks</li>
 * </ul>
 */
public final class ReadOnlyItemHandlerView implements IItemHandlerModifiable {

    private static final IItemHandler EMPTY_DELEGATE = new IItemHandler() {
        @Override
        public int getSlots() {
            return 0;
        }

        @Nonnull
        @Override
        public ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Nonnull
        @Override
        public ItemStack insertItem(int slot, @Nonnull ItemStack stack, boolean simulate) {
            return stack;
        }

        @Nonnull
        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 0;
        }
    };

    public static final ReadOnlyItemHandlerView EMPTY = new ReadOnlyItemHandlerView(EMPTY_DELEGATE);

    private final IItemHandler delegate;

    public ReadOnlyItemHandlerView(IItemHandler delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    /** Wraps {@code delegate}, or returns {@link #EMPTY} if {@code delegate} is {@code null}. */
    public static ReadOnlyItemHandlerView of(IItemHandler delegate) {
        if (delegate == null) {
            return EMPTY;
        }
        if (delegate instanceof ReadOnlyItemHandlerView existing) {
            return existing;
        }
        return new ReadOnlyItemHandlerView(delegate);
    }

    /**
     * Wraps {@code delegate} if it has at least {@code requiredSlots} slots, otherwise returns a
     * fixed-size empty read-only view of {@code requiredSlots} slots so MUI2 slot registration never
     * throws {@link IndexOutOfBoundsException} if a bound master disappears mid-open.
     */
    public static ReadOnlyItemHandlerView ofOrFixedEmpty(IItemHandler delegate, int requiredSlots) {
        if (delegate != null && delegate.getSlots() >= requiredSlots) {
            return of(delegate);
        }
        final int slotCount = Math.max(0, requiredSlots);
        return new ReadOnlyItemHandlerView(new IItemHandler() {
            @Override
            public int getSlots() {
                return slotCount;
            }

            @Nonnull
            @Override
            public ItemStack getStackInSlot(int slot) {
                return ItemStack.EMPTY;
            }

            @Nonnull
            @Override
            public ItemStack insertItem(int slot, @Nonnull ItemStack stack, boolean simulate) {
                return stack == null ? ItemStack.EMPTY : stack;
            }

            @Nonnull
            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return ItemStack.EMPTY;
            }

            @Override
            public int getSlotLimit(int slot) {
                return 0;
            }
        });
    }

    @Override
    public int getSlots() {
        return delegate.getSlots();
    }

    @Nonnull
    @Override
    public ItemStack getStackInSlot(int slot) {
        ItemStack stack = delegate.getStackInSlot(slot);
        return stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
    }

    @Nonnull
    @Override
    public ItemStack insertItem(int slot, @Nonnull ItemStack stack, boolean simulate) {
        return stack == null ? ItemStack.EMPTY : stack;
    }

    @Nonnull
    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return ItemStack.EMPTY;
    }

    @Override
    public int getSlotLimit(int slot) {
        return delegate.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, @Nonnull ItemStack stack) {
        return false;
    }

    @Override
    public void setStackInSlot(int slot, @Nonnull ItemStack stack) {
        // Intentionally no-op: prevents client packet spoofing from duping items or changing circuits.
    }
}
