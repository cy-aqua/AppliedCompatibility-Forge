package appeng.api.networking.storage;

import appeng.api.networking.IGridCache;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.ICellProvider;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IStorageChannel;
import appeng.api.storage.IStorageMonitorable;
import appeng.api.storage.data.IAEStack;

public interface IStorageGrid extends IGridCache, IStorageMonitorable {

    @Override
    <T extends IAEStack<T>> IMEMonitor<T> getInventory(IStorageChannel<T> channel);

    <T extends IAEStack<T>> void postAlterationOfStoredItems(IStorageChannel<T> chan, Iterable<T> input, IActionSource src);

    default void registerCellProvider(final ICellProvider cellProvider) {
    }

    default void unregisterCellProvider(final ICellProvider cellProvider) {
    }
}
