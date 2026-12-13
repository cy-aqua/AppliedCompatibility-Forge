package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.stacks.AEKey;
import appeng.api.config.AccessRestriction;

import java.math.BigInteger;
import java.util.function.BiConsumer;

/**
 * Abstract backend for {@link QuantumAccessStorageAdapter}, decoupling O(1) incremental ME storage
 * semantics (clamped {@link BigInteger} deltas, access/sticky/working-enabled checks, and direct
 * enumeration) from live Minecraft/GTLiteCore tile state so the core logic is directly testable.
 */
public interface QuantumStorageBackend {

    boolean matchesKey(AEKey key);

    boolean isFormed();

    boolean isWorkingEnabled();

    AccessRestriction getReadMode();

    boolean isSticky();

    int getPriority();

    String getDescription();

    BigInteger currentAmount(AEKey key);

    BigInteger maxInsertable(AEKey key);

    boolean isVoiding();

    /**
     * Performs a real (MODULATE) insertion into the underlying quantum storage and returns the
     * accepted amount (which may equal {@code amount} in voiding mode even when capacity is full).
     */
    BigInteger insertModulate(AEKey key, BigInteger amount);

    /**
     * Performs a real (MODULATE) extraction from the underlying quantum storage and returns the
     * extracted amount.
     */
    BigInteger extractModulate(AEKey key, BigInteger amount);

    /**
     * Enumerates all positive entries directly as {@link AEKey} + {@link BigInteger} pairs without
     * building intermediate legacy {@code IItemList} collections.
     */
    void forEachAvailable(BiConsumer<AEKey, BigInteger> consumer);

    void setInAdapterMutation(boolean active);
}
