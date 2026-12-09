package appeng.api.storage;

import appeng.api.storage.data.IAEStack;
import org.jetbrains.annotations.Nullable;

/**
 * Legacy bridge that lets a block expose its ME storage to other mods through a capability.
 * Storage-bus style consumers (the drawer integration among them) cast the capability value to this
 * interface and ask for the monitorable inventory.
 */
public interface IStorageMonitorableAccessor {

    @Nullable
    IStorageMonitorable getInventory();

    @Nullable
    IStorageMonitorable getInventory(@Nullable IAEStack<?> watchedStack);
}
