package appeng.capabilities;

import appeng.api.storage.IStorageMonitorableAccessor;
import net.minecraft.nbt.NBTBase;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityInject;
import net.minecraftforge.common.capabilities.ICapabilityProvider;

import javax.annotation.Nullable;

/**
 * Legacy capability holder. Mods compiled against the classic API read
 * {@code Capabilities.STORAGE_MONITORABLE_ACCESSOR} to find a block's ME storage; without this field
 * they throw NoClassDefFoundError/ClassNotFoundException the first time a neighbouring block is
 * inspected (which is what froze the client when a drawer was placed next to an ME network).
 * <p>
 * Nothing registers the capability here on purpose: a lookup simply returns nothing, and consumers
 * fall back to their own item handling instead of crashing.
 */
public final class Capabilities {

    @CapabilityInject(IStorageMonitorableAccessor.class)
    public static final Capability<IStorageMonitorableAccessor> STORAGE_MONITORABLE_ACCESSOR =
        null;

    private Capabilities() {
    }

    /** Kept for parity with the classic API; the capability is never provided by this shim. */
    public static final class StorageMonitorableAccessorCapability implements ICapabilityProvider {

        @Override
        public boolean hasCapability(Capability<?> capability, @Nullable EnumFacing facing) {
            return false;
        }

        @Override
        @Nullable
        public <T> T getCapability(Capability<T> capability, @Nullable EnumFacing facing) {
            return null;
        }
    }

    /** Unused NBT storage kept so the class shape matches the classic API. */
    public static final class NoopStorage implements Capability.IStorage<IStorageMonitorableAccessor> {

        @Override
        @Nullable
        public NBTBase writeNBT(Capability<IStorageMonitorableAccessor> capability,
                                IStorageMonitorableAccessor instance, EnumFacing side) {
            return null;
        }

        @Override
        public void readNBT(Capability<IStorageMonitorableAccessor> capability,
                            IStorageMonitorableAccessor instance, EnumFacing side, NBTBase nbt) {
        }
    }
}
