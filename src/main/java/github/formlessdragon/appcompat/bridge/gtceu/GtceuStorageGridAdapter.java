package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.networking.energy.IEnergyService;
import ae2.api.networking.storage.IStorageService;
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
    };

    private final IStorageService storage;
    private final IEnergyService energy;

    public GtceuStorageGridAdapter(final IStorageService storage, final IEnergyService energy) {
        this.storage = storage;
        this.energy = energy;
    }

    public static IStorageGrid offline() {
        return OFFLINE;
    }

    @Override
    public <T extends IAEStack<T>> IMEMonitor<T> getInventory(final IStorageChannel<T> channel) {
        return new GtceuMEMonitorAdapter<>(channel, this.storage, this.energy);
    }
}
