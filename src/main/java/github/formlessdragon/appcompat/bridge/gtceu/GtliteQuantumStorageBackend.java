package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.stacks.AEFluidKey;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import appeng.api.config.AccessRestriction;
import gregtech.api.metatileentity.IVoidable;
import gregtechlite.gtlitecore.api.capability.handler.QuantumStorageHandler;
import gregtechlite.gtlitecore.common.metatileentity.multiblock.storage.MultiblockQuantumChest;
import gregtechlite.gtlitecore.common.metatileentity.multiblock.storage.MultiblockQuantumTank;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Live {@link QuantumStorageBackend} bound to a {@code PartMachineQuantumAccessHatch} and its
 * formed {@link MultiblockQuantumChest} or {@link MultiblockQuantumTank} controller.
 */
public final class GtliteQuantumStorageBackend implements QuantumStorageBackend {

    private final QuantumAccessHatchBridge hatch;
    private final String description;
    private Map<Object, AEKey> rawKeyCache = new IdentityHashMap<>();

    public GtliteQuantumStorageBackend(final QuantumAccessHatchBridge hatch, final String description) {
        this.hatch = hatch;
        this.description = description == null || description.isEmpty() ? "Quantum Storage Access Hatch" : description;
    }

    @Override
    public boolean matchesKey(final AEKey key) {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest) {
            return key instanceof AEItemKey;
        }
        if (controller instanceof MultiblockQuantumTank) {
            return key instanceof AEFluidKey;
        }
        return false;
    }

    @Override
    public boolean isFormed() {
        return this.hatch.appcompat$getControllerKind() != QuantumAccessHatchBridge.CONTROLLER_NONE;
    }

    @Override
    public boolean isWorkingEnabled() {
        return this.hatch.appcompat$isControllerWorkingEnabled();
    }

    @Override
    public AccessRestriction getReadMode() {
        return this.hatch.appcompat$getReadMode();
    }

    @Override
    public boolean isSticky() {
        return this.hatch.appcompat$isSticky();
    }

    @Override
    public int getPriority() {
        return this.hatch.appcompat$getPriority();
    }

    @Override
    public String getDescription() {
        return this.description;
    }

    @Override
    public BigInteger currentAmount(final AEKey key) {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest chest && key instanceof AEItemKey itemKey) {
            return chest.itemStorage().currentAmount(itemKey.getReadOnlyStack());
        }
        if (controller instanceof MultiblockQuantumTank tank && key instanceof AEFluidKey fluidKey) {
            return tank.fluidStorage().currentAmount(fluidKey.toStack(1));
        }
        return BigInteger.ZERO;
    }

    @Override
    public BigInteger maxInsertable(final AEKey key) {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest chest && key instanceof AEItemKey itemKey) {
            return chest.itemStorage().maxInsertable(itemKey.getReadOnlyStack());
        }
        if (controller instanceof MultiblockQuantumTank tank && key instanceof AEFluidKey fluidKey) {
            return tank.fluidStorage().maxInsertable(fluidKey.toStack(1));
        }
        return BigInteger.ZERO;
    }

    @Override
    public boolean isVoiding() {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest chest) {
            final int mode = chest.getVoidingMode();
            return mode == IVoidable.VoidingMode.VOID_ITEMS.ordinal()
                || mode == IVoidable.VoidingMode.VOID_BOTH.ordinal();
        }
        if (controller instanceof MultiblockQuantumTank tank) {
            final int mode = tank.getVoidingMode();
            return mode == IVoidable.VoidingMode.VOID_FLUIDS.ordinal()
                || mode == IVoidable.VoidingMode.VOID_BOTH.ordinal();
        }
        return false;
    }

    @Override
    public BigInteger insertModulate(final AEKey key, final BigInteger amount) {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest chest && key instanceof AEItemKey itemKey) {
            return chest.insertItemStack(itemKey.toStack(1), amount, false);
        }
        if (controller instanceof MultiblockQuantumTank tank && key instanceof AEFluidKey fluidKey) {
            return tank.insertFluid(fluidKey.toStack(1), amount, false);
        }
        return BigInteger.ZERO;
    }

    @Override
    public BigInteger extractModulate(final AEKey key, final BigInteger amount) {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest chest && key instanceof AEItemKey itemKey) {
            return chest.extractItemStack(itemKey.toStack(1), amount, false);
        }
        if (controller instanceof MultiblockQuantumTank tank && key instanceof AEFluidKey fluidKey) {
            return tank.extractFluid(fluidKey.toStack(1), amount, false);
        }
        return BigInteger.ZERO;
    }

    @Override
    public void forEachAvailable(final BiConsumer<AEKey, BigInteger> consumer) {
        final Object controller = this.hatch.appcompat$getController();
        if (controller instanceof MultiblockQuantumChest chest) {
            enumerateHandler(chest.itemStorage(), true, consumer);
        } else if (controller instanceof MultiblockQuantumTank tank) {
            enumerateHandler(tank.fluidStorage(), false, consumer);
        }
    }

    @Override
    public void setInAdapterMutation(final boolean active) {
        this.hatch.appcompat$setInAdapterMutation(active);
    }

    private void enumerateHandler(final QuantumStorageHandler<?> storage,
                                  final boolean isItem,
                                  final BiConsumer<AEKey, BigInteger> consumer) {
        if (storage == null) {
            return;
        }
        if ((Object) storage instanceof QuantumStorageDirectAccess direct) {
            final Map<Object, AEKey> previousCache = this.rawKeyCache;
            final Map<Object, AEKey> nextCache = new IdentityHashMap<>(Math.max(16, direct.appcompat$entryCount()));
            direct.appcompat$forEachRaw((rawType, amount) -> {
                if (rawType == null || amount == null || amount.signum() <= 0) {
                    return;
                }
                AEKey key = previousCache.get(rawType);
                if (key == null) {
                    key = toAeKey(rawType, isItem);
                }
                if (key != null) {
                    nextCache.put(rawType, key);
                    consumer.accept(key, amount);
                }
            });
            this.rawKeyCache = nextCache;
            return;
        }

        // Fallback when direct-access mixin is not applied (reflectively avoids kotlin.Pair at compile time).
        final List<?> entries = invokeEntries(storage);
        for (int i = 0; i < entries.size(); i++) {
            final Object entry = entries.get(i);
            final Object rawKey = invokePairGetter(entry, "getFirst");
            final Object rawAmount = invokePairGetter(entry, "getSecond");
            if (!(rawAmount instanceof BigInteger amount) || amount.signum() <= 0) {
                continue;
            }
            final AEKey key = toAeKey(rawKey, isItem);
            if (key != null) {
                consumer.accept(key, amount);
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

    private static AEKey toAeKey(final Object rawType, final boolean isItem) {
        if (isItem && rawType instanceof ItemStack stack && !stack.isEmpty()) {
            return AEItemKey.of(stack);
        }
        if (!isItem && rawType instanceof FluidStack stack && stack.getFluid() != null) {
            return AEFluidKey.of(stack);
        }
        return null;
    }
}
