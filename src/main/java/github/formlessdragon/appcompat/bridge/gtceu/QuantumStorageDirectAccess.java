package github.formlessdragon.appcompat.bridge.gtceu;

import java.math.BigInteger;
import java.util.function.BiConsumer;

/**
 * Direct zero-copy read access to {@code QuantumStorageHandler}'s backing map, avoiding the
 * full {@code ItemStack.copy()} / {@code Pair} list allocation performed by {@code entries()}.
 */
public interface QuantumStorageDirectAccess {

    int appcompat$entryCount();

    /**
     * Visits every stored entry's raw key object (an {@code ItemStack} or {@code FluidStack}) and
     * current {@link BigInteger} amount without cloning the backing stacks. Callers MUST treat the
     * supplied key object as read-only and never mutate it in place.
     */
    void appcompat$forEachRaw(BiConsumer<Object, BigInteger> consumer);
}
