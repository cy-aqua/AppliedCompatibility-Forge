package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InputBatchOpsTest {
    @Test
    void clearOnlyClearsConfiguredSide() {
        long[] items = new long[16];
        long[] fluids = new long[16];
        items[0] = 64;
        items[2] = 128;
        items[15] = 16;
        fluids[0] = 1000;
        fluids[2] = 5000;
        fluids[15] = 250;
        long[] itemsBefore = items.clone();
        InputBatchOps.apply(fluids, true, InputBatchOps.Operation.CLEAR, 0, false);
        assertArrayEquals(items, itemsBefore);
        assertArrayEquals(new long[16], fluids);
        InputBatchOps.apply(items, false, InputBatchOps.Operation.CLEAR, 0, false);
        assertArrayEquals(new long[16], items);
        assertArrayEquals(new long[16], fluids);
    }

    @Test
    void initialUsesItemOneAndFluidThousand() {
        long[] items = new long[16];
        long[] fluids = new long[16];
        items[0] = 64;
        items[2] = 128;
        items[15] = 16;
        fluids[0] = 1000;
        fluids[2] = 5000;
        fluids[15] = 250;
        InputBatchOps.apply(items, false, InputBatchOps.Operation.INITIAL, 0, false);
        assertEquals(1, items[0]);
        assertEquals(0, items[1]);
        assertEquals(1, items[2]);
        assertEquals(1, items[15]);
        InputBatchOps.apply(fluids, true, InputBatchOps.Operation.INITIAL, 0, false);
        assertEquals(1000, fluids[0]);
        assertEquals(0, fluids[1]);
        assertEquals(1000, fluids[2]);
        assertEquals(1000, fluids[15]);
    }

    @Test
    void multiplyAndDivideAreBounded() {
        assertEquals(128, InputBatchOps.multiply(64, 2));
        assertEquals(500000, InputBatchOps.multiply(50000, 10));
        assertEquals(1, InputBatchOps.divide(1, 2));
        assertEquals(1, InputBatchOps.divide(1, 10));
        assertEquals(2, InputBatchOps.divide(5, 2));
        assertEquals(333, InputBatchOps.divide(1000, 3));
        assertEquals(Integer.MAX_VALUE, InputBatchOps.multiply(Integer.MAX_VALUE, 10));
        assertEquals(Integer.MAX_VALUE, InputBatchOps.multiply(Integer.MAX_VALUE, 2));

        long[] items = {5, 0, 1, 100};
        InputBatchOps.apply(items, false, InputBatchOps.Operation.MULTIPLY, 3, false);
        assertArrayEquals(new long[]{15, 0, 3, 300}, items);
        InputBatchOps.apply(items, false, InputBatchOps.Operation.MULTIPLY, 2, true);
        assertArrayEquals(new long[]{7, 0, 1, 150}, items);
    }

    @Test
    void addAndSubtractAreBounded() {
        assertEquals(10, InputBatchOps.add(1, 10));
        assertEquals(100, InputBatchOps.add(1, 100));
        assertEquals(1000, InputBatchOps.add(1, 1000));
        assertEquals(2, InputBatchOps.add(1, 1));
        assertEquals(20, InputBatchOps.add(10, 10));
        assertEquals(2000, InputBatchOps.add(1000, 1000));
        assertEquals(1000, InputBatchOps.subtract(1010, 10));
        assertEquals(1, InputBatchOps.subtract(10, 10));
        assertEquals(11, InputBatchOps.add(10, 1));
        assertEquals(Integer.MAX_VALUE, InputBatchOps.add(Integer.MAX_VALUE, 1));
        assertEquals(Integer.MAX_VALUE, InputBatchOps.add(2147483000L, 1000));
        assertEquals(1, InputBatchOps.subtract(1, 1));
        assertEquals(1, InputBatchOps.subtract(5, 10));
        assertEquals(495, InputBatchOps.subtract(500, 5));

        long[] fluids = {1, 0, 999, Integer.MAX_VALUE};
        InputBatchOps.apply(fluids, true, InputBatchOps.Operation.ADD, 100, false);
        assertArrayEquals(new long[]{100, 0, 1099, Integer.MAX_VALUE}, fluids);
        InputBatchOps.apply(fluids, true, InputBatchOps.Operation.ADD, 1000, true);
        assertArrayEquals(new long[]{1, 0, 99, (long)Integer.MAX_VALUE - 1000}, fluids);
    }

    @Test
    void itemAndFluidSidesAreIsolated() {
        long[] items = {10, 0, 20};
        long[] fluids = {1000, 0, 3000};
        long[] fluidsBefore = fluids.clone();
        InputBatchOps.apply(items, false, InputBatchOps.Operation.MULTIPLY, 5, false);
        assertArrayEquals(fluidsBefore, fluids);
        assertArrayEquals(new long[]{50, 0, 100}, items);
        InputBatchOps.apply(fluids, true, InputBatchOps.Operation.ADD, 100, false);
        assertArrayEquals(new long[]{1100, 0, 3100}, fluids);
        assertArrayEquals(new long[]{50, 0, 100}, items);
    }

    @Test
    void validationRejectsUnknownOperationsAndAmounts() {
        assertTrue(InputBatchOps.valid(InputBatchOps.Operation.CLEAR, 0));
        assertTrue(InputBatchOps.valid(InputBatchOps.Operation.INITIAL, 0));
        assertFalse(InputBatchOps.valid(InputBatchOps.Operation.CLEAR, 1));
        assertFalse(InputBatchOps.valid(InputBatchOps.Operation.INITIAL, 1));
        assertFalse(InputBatchOps.valid(null, 0));
        for (int factor : new int[]{2, 3, 5, 10}) assertTrue(InputBatchOps.valid(InputBatchOps.Operation.MULTIPLY, factor));
        for (int delta : new int[]{1, 10, 100, 1000}) assertTrue(InputBatchOps.valid(InputBatchOps.Operation.ADD, delta));
        for (int bad : new int[]{0, 4, 7, 100, -2, Integer.MAX_VALUE}) {
            assertFalse(InputBatchOps.valid(InputBatchOps.Operation.MULTIPLY, bad));
        }
        for (int bad : new int[]{0, 2, 7, 10000, -1, Integer.MAX_VALUE}) {
            assertFalse(InputBatchOps.valid(InputBatchOps.Operation.ADD, bad));
        }
        long[] config = {10, 20};
        InputBatchOps.apply(config, false, InputBatchOps.Operation.MULTIPLY, 4, false);
        assertArrayEquals(new long[]{10, 20}, config);
        InputBatchOps.apply(config, false, InputBatchOps.Operation.ADD, 2, true);
        assertArrayEquals(new long[]{10, 20}, config);
        InputBatchOps.apply(config, false, null, 0, false);
        assertArrayEquals(new long[]{10, 20}, config);
    }

    @Test
    void computeLeavesEmptySlotsEmpty() {
        for (InputBatchOps.Operation operation : InputBatchOps.Operation.values()) {
            int amount = operation == InputBatchOps.Operation.MULTIPLY ? 2
                : operation == InputBatchOps.Operation.ADD ? 10 : 0;
            assertEquals(0, InputBatchOps.compute(0, false, operation, amount, false));
            assertEquals(0, InputBatchOps.compute(0, true, operation, amount, true));
        }
    }
}
