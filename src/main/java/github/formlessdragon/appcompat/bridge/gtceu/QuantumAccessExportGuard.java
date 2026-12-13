package github.formlessdragon.appcompat.bridge.gtceu;

import gregtech.api.capability.IMultipleTankHandler;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.ItemHandlerList;
import gregtechlite.gtlitecore.api.capability.handler.QuantumStorageHandler;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/**
 * Early-stop export helpers for {@code MultiblockQuantumChest.exportItems} and
 * {@code MultiblockQuantumTank.exportFluids}.
 * <p>
 * Original GTLiteCore exports iterate {@code storage.entries()} (cloning all N stored stacks) across
 * every output slot S every 20 ticks even when the output bus/hatch is completely full (O(N * S)).
 * These helpers first collect only slots/tanks with remaining room in O(S)/O(T), return immediately
 * when full, and break as soon as all candidate slots/tanks fill up.
 */
public final class QuantumAccessExportGuard {

    private static final BigInteger MAX_INT_BIG = BigInteger.valueOf(Integer.MAX_VALUE);

    private QuantumAccessExportGuard() {
    }

    /**
     * Pure-logic slot fullness check usable by both runtime export and unit tests.
     */
    public static boolean isItemSlotFull(final ItemStack stack, final int slotLimit) {
        if (slotLimit <= 0) {
            return true;
        }
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        final int effectiveLimit = Math.min(stack.getMaxStackSize(), slotLimit);
        return stack.getCount() >= effectiveLimit;
    }

    /**
     * Returns {@code true} if any items were extracted from storage (caller should mark dirty).
     */
    public static boolean exportItems(final QuantumStorageHandler<ItemStack> storage,
                                      final ItemHandlerList exportItems) {
        if (storage == null || exportItems == null || storage.isEmpty()) {
            return false;
        }
        final int slotCount = exportItems.getSlots();
        if (slotCount <= 0) {
            return false;
        }

        final List<Integer> openSlots = new ArrayList<>();
        for (int slot = 0; slot < slotCount; slot++) {
            final ItemStack existing = exportItems.getStackInSlot(slot);
            if (!isItemSlotFull(existing, exportItems.getSlotLimit(slot))) {
                openSlots.add(slot);
            }
        }
        if (openSlots.isEmpty()) {
            return false;
        }

        // Collect a lightweight snapshot of keys and counts to avoid ConcurrentModificationException
        // when storage.extract removes depleted entries from LinkedHashMap.
        final List<Object> rawKeys = new ArrayList<>();
        final List<BigInteger> rawAmounts = new ArrayList<>();
        collectSnapshot(storage, rawKeys, rawAmounts);

        boolean changed = false;
        for (int idx = 0; idx < rawKeys.size() && !openSlots.isEmpty(); idx++) {
            final Object keyObj = rawKeys.get(idx);
            final BigInteger amount = rawAmounts.get(idx);
            if (!(keyObj instanceof ItemStack template) || template.isEmpty() || amount == null || amount.signum() <= 0) {
                continue;
            }
            long remaining = amount.compareTo(MAX_INT_BIG) > 0 ? Integer.MAX_VALUE : amount.longValue();
            long exported = 0L;

            for (int i = 0; i < openSlots.size() && remaining > 0L; ) {
                final int slot = openSlots.get(i);
                final int tryAmount = (int) Math.min(remaining, 64L);
                final ItemStack toInsert = template.copy();
                toInsert.setCount(tryAmount);
                final ItemStack leftover = exportItems.insertItem(slot, toInsert, false);
                final int moved = tryAmount - (leftover == null || leftover.isEmpty() ? 0 : leftover.getCount());
                if (moved > 0) {
                    remaining -= moved;
                    exported += moved;
                }
                if (isItemSlotFull(exportItems.getStackInSlot(slot), exportItems.getSlotLimit(slot))) {
                    openSlots.remove(i);
                } else {
                    i++;
                }
            }

            if (exported > 0L) {
                storage.extract(template.copy(), BigInteger.valueOf(exported));
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Returns {@code true} if any fluid was extracted from storage (caller should mark dirty).
     */
    public static boolean exportFluids(final QuantumStorageHandler<FluidStack> storage,
                                       final FluidTankList exportFluids) {
        if (storage == null || exportFluids == null || storage.isEmpty()) {
            return false;
        }
        final List<IMultipleTankHandler.ITankEntry> tanks = exportFluids.getFluidTanks();
        if (tanks == null || tanks.isEmpty()) {
            return false;
        }

        final List<IMultipleTankHandler.ITankEntry> openTanks = new ArrayList<>();
        for (int i = 0; i < tanks.size(); i++) {
            final IMultipleTankHandler.ITankEntry tank = tanks.get(i);
            if (tank != null && tank.getFluidAmount() < tank.getCapacity()) {
                openTanks.add(tank);
            }
        }
        if (openTanks.isEmpty()) {
            return false;
        }

        final List<Object> rawKeys = new ArrayList<>();
        final List<BigInteger> rawAmounts = new ArrayList<>();
        collectSnapshot(storage, rawKeys, rawAmounts);

        boolean changed = false;
        for (int idx = 0; idx < rawKeys.size() && !openTanks.isEmpty(); idx++) {
            final Object keyObj = rawKeys.get(idx);
            final BigInteger amount = rawAmounts.get(idx);
            if (!(keyObj instanceof FluidStack template) || template.getFluid() == null || amount == null || amount.signum() <= 0) {
                continue;
            }
            long remaining = amount.compareTo(MAX_INT_BIG) > 0 ? Integer.MAX_VALUE : amount.longValue();
            long exported = 0L;

            for (int i = 0; i < openTanks.size() && remaining > 0L; ) {
                final IMultipleTankHandler.ITankEntry tank = openTanks.get(i);
                final int free = tank.getCapacity() - tank.getFluidAmount();
                if (free <= 0) {
                    openTanks.remove(i);
                    continue;
                }
                final int tryAmount = (int) Math.min(remaining, free);
                final FluidStack toFill = new FluidStack(template, tryAmount);
                final int filled = tank.fill(toFill, true);
                if (filled > 0) {
                    remaining -= filled;
                    exported += filled;
                }
                if (tank.getFluidAmount() >= tank.getCapacity()) {
                    openTanks.remove(i);
                } else {
                    i++;
                }
            }

            if (exported > 0L) {
                storage.extract(template.copy(), BigInteger.valueOf(exported));
                changed = true;
            }
        }
        return changed;
    }

    private static void collectSnapshot(final QuantumStorageHandler<?> storage,
                                        final List<Object> keysOut,
                                        final List<BigInteger> amountsOut) {
        if ((Object) storage instanceof QuantumStorageDirectAccess direct) {
            direct.appcompat$forEachRaw((rawKey, amount) -> {
                if (rawKey != null && amount != null && amount.signum() > 0) {
                    keysOut.add(rawKey);
                    amountsOut.add(amount);
                }
            });
            return;
        }
        final List<?> entries = invokeEntries(storage);
        for (int i = 0; i < entries.size(); i++) {
            final Object entry = entries.get(i);
            final Object first = invokePairGetter(entry, "getFirst");
            final Object second = invokePairGetter(entry, "getSecond");
            if (first != null && second instanceof BigInteger amount && amount.signum() > 0) {
                keysOut.add(first);
                amountsOut.add(amount);
            }
        }
    }

    private static List<?> invokeEntries(final Object storage) {
        try {
            final Object result = storage.getClass().getMethod("entries").invoke(storage);
            return result instanceof List<?> list ? list : java.util.Collections.emptyList();
        } catch (ReflectiveOperationException ignored) {
            return java.util.Collections.emptyList();
        }
    }

    private static Object invokePairGetter(final Object pair, final String methodName) {
        if (pair == null) {
            return null;
        }
        try {
            final Method getter = pair.getClass().getMethod(methodName);
            return getter.invoke(pair);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}
