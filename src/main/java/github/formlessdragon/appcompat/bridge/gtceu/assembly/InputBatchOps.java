package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.data.IAEStack;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAESlot;

final class InputBatchOps {
    static final long MIN = 1;
    static final long MAX = Integer.MAX_VALUE;
    static final int ITEM_INITIAL = 1;
    static final int FLUID_INITIAL = 1000;
    static final int[] FACTORS = {2, 3, 5, 10};
    static final int[] DELTAS = {1, 10, 100, 1000};

    enum Operation { CLEAR, INITIAL, MULTIPLY, ADD }

    private InputBatchOps() {
    }

    static long initial(boolean fluid) {
        return fluid ? FLUID_INITIAL : ITEM_INITIAL;
    }

    static boolean valid(Operation operation, int amount) {
        if (operation == null) return false;
        switch (operation) {
            case CLEAR:
            case INITIAL:
                return amount == 0;
            case MULTIPLY:
                return validFactor(amount);
            case ADD:
                return validDelta(amount);
            default:
                return false;
        }
    }

    static boolean validFactor(int factor) {
        for (int allowed : FACTORS) if (factor == allowed) return true;
        return false;
    }

    static boolean validDelta(int delta) {
        for (int allowed : DELTAS) if (delta == allowed) return true;
        return false;
    }

    static long multiply(long old, int factor) {
        long result = old * (long)factor;
        if (result > MAX) return MAX;
        return Math.max(MIN, result);
    }

    static long divide(long old, int factor) {
        return Math.max(MIN, old / factor);
    }

    static long add(long old, int delta) {
        if (old == MIN && delta > 1) return delta;
        long result = old + (long)delta;
        if (result > MAX) return MAX;
        return Math.max(MIN, result);
    }

    static long subtract(long old, int delta) {
        return Math.max(MIN, old - delta);
    }

    static long compute(long old, boolean fluid, Operation operation, int amount, boolean shift) {
        if (operation == Operation.CLEAR) return 0;
        if (old <= 0) return 0;
        if (operation == Operation.INITIAL) return initial(fluid);
        if (operation == Operation.MULTIPLY) {
            if (!validFactor(amount)) return old;
            return shift ? divide(old, amount) : multiply(old, amount);
        }
        if (operation == Operation.ADD) {
            if (!validDelta(amount)) return old;
            return shift ? subtract(old, amount) : add(old, amount);
        }
        return old;
    }

    // Pure array form used by the unit tests and by callers that only track counts (0 = empty).
    static void apply(long[] configs, boolean fluid, Operation operation, int amount, boolean shift) {
        if (!valid(operation, amount)) return;
        for (int i = 0; i < configs.length; i++) {
            configs[i] = compute(configs[i], fluid, operation, amount, shift);
        }
    }

    static void apply(ExportOnlyAESlot<?>[] slots, boolean fluid, Operation operation, int amount, boolean shift) {
        if (!valid(operation, amount)) return;
        for (ExportOnlyAESlot<?> slot : slots) {
            IAEStack<?> config = slot.getConfig();
            long old = config == null ? 0 : config.getStackSize();
            long next = compute(old, fluid, operation, amount, shift);
            if (next <= 0) {
                if (config != null) slot.setConfig(null);
            } else if (config != null && next != old) {
                config.setStackSize(next);
            }
        }
    }
}
