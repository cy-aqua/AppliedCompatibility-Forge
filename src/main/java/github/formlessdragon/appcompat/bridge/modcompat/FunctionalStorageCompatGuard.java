package github.formlessdragon.appcompat.bridge.modcompat;

import appeng.capabilities.Capabilities;
import net.minecraftforge.common.capabilities.Capability;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime guard for FunctionalStorageLegacy's classic AE2 capability bridge under AE2 Supergiant.
 * <p>
 * AppliedCompatibility intentionally leaves {@link Capabilities#STORAGE_MONITORABLE_ACCESSOR}
 * unregistered ({@code null}) because AE2 Supergiant does not use classic AE2's
 * {@code IStorageMonitorableAccessor} capability. FunctionalStorageLegacy's
 * {@code AE2CapabilityHelper.isStorageAccessor(Capability)} performs a raw reference comparison
 * {@code cap == Capabilities.STORAGE_MONITORABLE_ACCESSOR}, which falsely returns {@code true}
 * for any {@code null} capability query (for example from an unregistered optional mod capability),
 * causing {@code ControllableDrawerTile.getCapability} to instantiate and return a classic AE2
 * {@code DrawerStorageAccessor} for the wrong capability.
 * <p>
 * Keeps zero references to any FunctionalStorageLegacy class.
 */
public final class FunctionalStorageCompatGuard {

    private FunctionalStorageCompatGuard() {
    }

    /**
     * Returns {@code true} when FunctionalStorageLegacy's classic AE2 compatibility should report
     * not loaded (i.e. {@link Capabilities#STORAGE_MONITORABLE_ACCESSOR} is {@code null}).
     */
    public static boolean shouldDisableLegacyAe2Compat() {
        return shouldDisableLegacyAe2Compat(Capabilities.STORAGE_MONITORABLE_ACCESSOR);
    }

    static boolean shouldDisableLegacyAe2Compat(@Nullable final Capability<?> storageAccessorCapability) {
        return storageAccessorCapability == null;
    }

    /**
     * Returns {@code true} when {@code AE2CapabilityHelper.isStorageAccessor(capability)} must
     * return {@code false} immediately (either the queried capability is {@code null} or the
     * legacy AE2 capability itself is {@code null}).
     */
    public static boolean shouldRejectStorageAccessorCapability(@Nullable final Capability<?> queried) {
        return shouldRejectStorageAccessorCapability(queried, Capabilities.STORAGE_MONITORABLE_ACCESSOR);
    }

    static boolean shouldRejectStorageAccessorCapability(@Nullable final Capability<?> queried,
                                                         @Nullable final Capability<?> storageAccessorCapability) {
        return queried == null || storageAccessorCapability == null;
    }
}
