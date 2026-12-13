package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.config.Actionable;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.MEStorage;
import ae2.api.storage.MEStorageChangeListener;
import ae2.api.storage.MEStorageMonitor;
import appeng.api.config.AccessRestriction;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Direct O(1) {@link MEStorageMonitor} adapter for GTLiteCore's Large Quantum Item/Fluid Storage
 * Arrays via {@code PartMachineQuantumAccessHatch}.
 * <p>
 * Key properties:
 * <ul>
 *     <li>Bypasses redundant {@code canAccept()} double-simulation and legacy {@code IItemList}
 *     re-boxing on every operation.</li>
 *     <li>Suppresses reentrant {@code postAlterationOfStoredItems} / {@code notifyME} callbacks
 *     during AE-initiated mutations and emits exact clamped O(1) {@code onStackChange} deltas.</li>
 *     <li>Handles {@link BigInteger} amounts exceeding {@link Long#MAX_VALUE} (T5-T9 Quantum
 *     Storage Units) by computing {@code clampLong(after) - clampLong(before)}, preventing
 *     {@code StorageService.applyMonitorDelta} saturation errors and full rescans.</li>
 *     <li>Enforces {@link AccessRestriction}, soft-mallet {@code isWorkingEnabled()} (hiding
 *     contents and blocking I/O when paused), and AE-aligned {@code isStickyStorageFor} semantics.</li>
 * </ul>
 */
public final class QuantumAccessStorageAdapter implements MEStorageMonitor {

    public static final BigInteger MAX_LONG_BIG = BigInteger.valueOf(Long.MAX_VALUE);

    private final QuantumStorageBackend backend;
    private final Map<MEStorageChangeListener, Object> listeners = new IdentityHashMap<>();

    public QuantumAccessStorageAdapter(final QuantumStorageBackend backend) {
        this.backend = Objects.requireNonNull(backend, "backend");
    }

    public static long clampToLong(final BigInteger value) {
        if (value == null || value.signum() <= 0) {
            return 0L;
        }
        if (value.compareTo(MAX_LONG_BIG) >= 0) {
            return Long.MAX_VALUE;
        }
        return value.longValue();
    }

    public static long computeClampedDelta(final BigInteger before, final BigInteger after) {
        return clampToLong(after) - clampToLong(before);
    }

    @Override
    public void addListener(final MEStorageChangeListener listener, final Object verificationToken) {
        Objects.requireNonNull(listener, "listener");
        if (this.listeners.containsKey(listener)) {
            throw new IllegalStateException("Listener already registered");
        }
        this.listeners.put(listener, verificationToken);
    }

    @Override
    public void removeListener(final MEStorageChangeListener listener) {
        if (listener != null) {
            this.listeners.remove(listener);
        }
    }

    @Override
    public boolean isPreferredStorageFor(final AEKey what, final IActionSource source) {
        if (what == null || !this.backend.matchesKey(what) || !canInsertNow()) {
            return false;
        }
        final BigInteger current = this.backend.currentAmount(what);
        return current != null && current.signum() > 0;
    }

    @Override
    public boolean isStickyStorageFor(final AEKey what, final IActionSource source) {
        if (what == null || !this.backend.isSticky() || !this.backend.matchesKey(what) || !canInsertNow()) {
            return false;
        }
        final BigInteger current = this.backend.currentAmount(what);
        return current != null && current.signum() > 0;
    }

    @Override
    public long insert(final AEKey what, final long amount, final Actionable mode, final IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        if (amount <= 0L || !this.backend.matchesKey(what) || !canInsertNow()) {
            return 0L;
        }

        final BigInteger requested = BigInteger.valueOf(amount);
        if (mode == Actionable.SIMULATE) {
            if (this.backend.isVoiding()) {
                return amount;
            }
            final BigInteger maxInsertable = this.backend.maxInsertable(what);
            if (maxInsertable == null || maxInsertable.signum() <= 0) {
                return 0L;
            }
            return clampToLong(requested.min(maxInsertable));
        }

        final BigInteger before = this.backend.currentAmount(what);
        final BigInteger accepted;
        final BigInteger after;
        this.backend.setInAdapterMutation(true);
        try {
            accepted = this.backend.insertModulate(what, requested);
            after = this.backend.currentAmount(what);
        } finally {
            this.backend.setInAdapterMutation(false);
        }

        final long acceptedLong = Math.min(amount, clampToLong(accepted));
        if (canReadNow()) {
            emitClampedChange(what, before, after);
        }
        return acceptedLong;
    }

    @Override
    public long extract(final AEKey what, final long amount, final Actionable mode, final IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        if (amount <= 0L || !this.backend.matchesKey(what) || !canReadNow()) {
            return 0L;
        }

        final BigInteger before = this.backend.currentAmount(what);
        if (before == null || before.signum() <= 0) {
            return 0L;
        }
        final BigInteger requested = BigInteger.valueOf(amount);
        if (mode == Actionable.SIMULATE) {
            return clampToLong(requested.min(before));
        }

        final BigInteger taken;
        final BigInteger after;
        this.backend.setInAdapterMutation(true);
        try {
            taken = this.backend.extractModulate(what, requested);
            after = this.backend.currentAmount(what);
        } finally {
            this.backend.setInAdapterMutation(false);
        }

        final long takenLong = Math.min(amount, clampToLong(taken));
        if (takenLong > 0L) {
            emitClampedChange(what, before, after);
        }
        return takenLong;
    }

    @Override
    public void getAvailableStacks(final KeyCounter out) {
        if (out == null || !canReadNow()) {
            return;
        }
        this.backend.forEachAvailable((key, amount) -> {
            if (key == null) {
                return;
            }
            final long clamped = clampToLong(amount);
            if (clamped > 0L) {
                out.add(key, clamped);
            }
        });
    }

    /**
     * Pushes an O(1) incremental change originating outside AE (for example, GT input/output buses
     * mutating {@code QuantumStorageHandler} directly) without triggering {@code invalidateCache()}.
     */
    public void onExternalChange(final AEKey key, final BigInteger signedDelta) {
        if (key == null || signedDelta == null || signedDelta.signum() == 0) {
            return;
        }
        if (!this.backend.matchesKey(key) || !canReadNow()) {
            return;
        }
        final BigInteger after = this.backend.currentAmount(key);
        final BigInteger safeAfter = after == null ? BigInteger.ZERO : after;
        final BigInteger beforeRaw = safeAfter.subtract(signedDelta);
        final BigInteger safeBefore = beforeRaw.signum() < 0 ? BigInteger.ZERO : beforeRaw;
        emitClampedChange(key, safeBefore, safeAfter);
    }

    private void emitClampedChange(final AEKey what, final BigInteger before, final BigInteger after) {
        final long beforeClamped = clampToLong(before);
        final long afterClamped = clampToLong(after);
        final long delta = afterClamped - beforeClamped;
        if (delta == 0L) {
            return;
        }
        // Supergiant's StorageService.applyMonitorDelta logs an error when current == Long.MAX_VALUE
        // and delta < 0. When crossing downward from saturated Long.MAX_VALUE into normal long range,
        // request a single silent list refresh via onListUpdate() instead.
        if (beforeClamped == Long.MAX_VALUE && delta < 0L) {
            notifyListUpdate();
            return;
        }
        notifyStackChange(what, delta);
    }

    @Override
    public ITextComponent getDescription() {
        return new TextComponentString(this.backend.getDescription());
    }

    private boolean canInsertNow() {
        if (!this.backend.isFormed() || !this.backend.isWorkingEnabled()) {
            return false;
        }
        final AccessRestriction access = this.backend.getReadMode();
        return access != null && access.hasPermission(AccessRestriction.WRITE);
    }

    private boolean canReadNow() {
        if (!this.backend.isFormed() || !this.backend.isWorkingEnabled()) {
            return false;
        }
        final AccessRestriction access = this.backend.getReadMode();
        return access != null && access.hasPermission(AccessRestriction.READ);
    }

    private void notifyStackChange(final AEKey what, final long delta) {
        if (this.listeners.isEmpty() || delta == 0L) {
            return;
        }
        final List<Map.Entry<MEStorageChangeListener, Object>> snapshot = new ArrayList<>(this.listeners.entrySet());
        for (int i = 0; i < snapshot.size(); i++) {
            final Map.Entry<MEStorageChangeListener, Object> entry = snapshot.get(i);
            final MEStorageChangeListener listener = entry.getKey();
            if (!this.listeners.containsKey(listener)) {
                continue;
            }
            if (!listener.isValid(entry.getValue())) {
                this.listeners.remove(listener);
                continue;
            }
            listener.onStackChange(what, delta);
        }
    }

    private void notifyListUpdate() {
        if (this.listeners.isEmpty()) {
            return;
        }
        final List<Map.Entry<MEStorageChangeListener, Object>> snapshot = new ArrayList<>(this.listeners.entrySet());
        for (int i = 0; i < snapshot.size(); i++) {
            final Map.Entry<MEStorageChangeListener, Object> entry = snapshot.get(i);
            final MEStorageChangeListener listener = entry.getKey();
            if (!this.listeners.containsKey(listener)) {
                continue;
            }
            if (!listener.isValid(entry.getValue())) {
                this.listeners.remove(listener);
                continue;
            }
            listener.onListUpdate();
        }
    }
}
