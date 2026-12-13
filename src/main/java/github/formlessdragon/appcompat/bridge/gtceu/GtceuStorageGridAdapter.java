package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.networking.energy.IEnergyService;
import ae2.api.networking.storage.IStorageService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IStorageChannel;
import appeng.api.storage.data.IAEStack;

public final class GtceuStorageGridAdapter implements IStorageGrid {

    /**
     * Returned while the node has no grid yet. GregTech asks for the monitor during chunk load and
     * only guards against a null monitor, never a null storage grid, so getStorage() must answer
     * something even when the network is not up; an offline adapter yields a null inventory and the
     * machine simply reports no contents until the grid comes online.
     */
    private static final IStorageGrid OFFLINE = new IStorageGrid() {
        @Override
        public <T extends IAEStack<T>> IMEMonitor<T> getInventory(final IStorageChannel<T> channel) {
            return null;
        }

        @Override
        public <T extends IAEStack<T>> void postAlterationOfStoredItems(final IStorageChannel<T> chan,
                                                                        final Iterable<T> input,
                                                                        final IActionSource src) {
        }
    };

    private final IStorageService storage;
    private final IEnergyService energy;

    public GtceuStorageGridAdapter(final IStorageService storage, final IEnergyService energy) {
        this.storage = storage;
        this.energy = energy;
    }

    /**
     * Throws the legacy {@code GridAccessException} without a {@code throws} clause.
     * <p>
     * The bridge methods that report an absent grid keep their old signatures, which callers were
     * compiled against, so the checked exception is thrown through a generic sneaky-throw. Callers in
     * this pack catch it exactly like the original mod does.
     */
    public static RuntimeException addressUnavailable() {
        return GtceuStorageGridAdapter.<RuntimeException>sneakyThrow(new appeng.me.GridAccessException());
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T sneakyThrow(final Throwable throwable) throws T {
        throw (T) throwable;
    }

    public static IStorageGrid offline() {
        return OFFLINE;
    }

    @Override
    public <T extends IAEStack<T>> IMEMonitor<T> getInventory(final IStorageChannel<T> channel) {
        return new GtceuMEMonitorAdapter<>(channel, this.storage, this.energy);
    }

    @Override
    public <T extends IAEStack<T>> void postAlterationOfStoredItems(final IStorageChannel<T> chan,
                                                                    final Iterable<T> input,
                                                                    final IActionSource src) {
        if (this.storage == null || input == null) {
            return;
        }
        boolean hasAnyChange = false;
        for (final T stack : input) {
            if (stack != null) {
                hasAnyChange = true;
                break;
            }
        }
        if (hasAnyChange) {
            // Supergiant's StorageService coalesces invalidateCache() into one end-of-tick rebuild
            // and publishes exact per-key diffs to all connected terminals and storage watchers.
            this.storage.invalidateCache();
        }
    }
}
