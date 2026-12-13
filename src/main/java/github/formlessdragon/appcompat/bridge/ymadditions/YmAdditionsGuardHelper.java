package github.formlessdragon.appcompat.bridge.ymadditions;

import github.formlessdragon.appcompat.AppliedCompatibility;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Pure-Java safety guards for optional {@code ymadditions} ({@code ME无线收发器}) mixins.
 * <p>
 * Keeps zero compile-time dependency on {@code ymadditions} so AppliedCompatibility compiles and
 * runs identically whether or not {@code ymadditions} is installed.
 */
public final class YmAdditionsGuardHelper {

    @FunctionalInterface
    public interface HeadDimensionResolver {
        @Nullable Integer resolveHeadDimension(World world, UUID networkUuid);
    }

    private static volatile boolean reflectionInitialized;
    private static volatile boolean reflectionFailed;
    private static volatile Method dataStorageGet;
    private static volatile Method dataStorageGetNetwork;
    private static volatile Method networkGetSendPos;
    private static volatile Method blockPosDimGetDimension;

    private static volatile HeadDimensionResolver resolverOverride;

    private YmAdditionsGuardHelper() {
    }

    /**
     * Safely looks up a receiver {@link TileEntity} during {@code TileNetworkHub.breakConnection()}.
     * Returns {@code null} instead of throwing NPE when the target dimension is unloaded or
     * force-loading an unloaded chunk.
     */
    @Nullable
    public static TileEntity getLoadedTileEntity(@Nullable final World world, @Nullable final BlockPos pos) {
        if (world == null || pos == null || !world.isBlockLoaded(pos)) {
            return null;
        }
        return world.getTileEntity(pos);
    }

    /**
     * Checks whether the given world's dimension matches the stored {@code sendPos} dimension of
     * {@code networkUuid}. Prevents a receiver placed at the same {@code (x, y, z)} in another
     * dimension from promoting itself to {@code isHead = true}.
     */
    public static boolean matchesNetworkHeadDimension(@Nullable final World world, @Nullable final UUID networkUuid) {
        if (world == null || world.provider == null || networkUuid == null) {
            return false;
        }
        final HeadDimensionResolver override = resolverOverride;
        if (override != null) {
            return matchesHeadDimension(world.provider.getDimension(), override.resolveHeadDimension(world, networkUuid));
        }
        final Integer headDim = resolveHeadDimensionReflectively(world, networkUuid);
        if (headDim == null) {
            // If reflection itself failed on an unexpected upstream version, fail open so real heads
            // are not demoted; if the network or sendPos simply does not exist, return false.
            return reflectionFailed;
        }
        return matchesHeadDimension(world.provider.getDimension(), headDim);
    }

    public static boolean matchesHeadDimension(final int worldDimension, @Nullable final Integer networkHeadDimension) {
        return networkHeadDimension != null && worldDimension == networkHeadDimension.intValue();
    }

    /**
     * Guards {@code TileNetworkHub.onChunkUnload()} from touching {@code DataStorage} on the client
     * side or when no network is bound.
     */
    public static boolean shouldSkipChunkUnload(@Nullable final World world, @Nullable final UUID networkUuid) {
        return world == null || world.isRemote || networkUuid == null;
    }

    /**
     * Returns {@code true} only when the head hub's connection state has not been synced yet or
     * changed since the last {@code sync()}, avoiding unconditional 20-tick block updates.
     */
    public static boolean shouldSyncConnectedState(@Nullable final Boolean lastSyncedConnected,
                                                   final boolean currentConnected) {
        return lastSyncedConnected == null || lastSyncedConnected.booleanValue() != currentConnected;
    }

    /**
     * Replaces the misleading trailing {@code "RF/t"} unit rendered by {@code GuiNetworkHubCore}
     * with {@code "AE/t"} (the actual unit passed to {@code IManagedGridNode.setIdlePowerUsage}).
     */
    @Nullable
    public static String replacePowerUnitRfWithAe(@Nullable final String text) {
        if (text != null && text.endsWith("RF/t")) {
            return text.substring(0, text.length() - 4) + "AE/t";
        }
        return text;
    }

    static void setResolverOverrideForTesting(@Nullable final HeadDimensionResolver resolver) {
        resolverOverride = resolver;
    }

    @Nullable
    private static Integer resolveHeadDimensionReflectively(final World world, final UUID networkUuid) {
        if (!ensureReflectionInitialized()) {
            return null;
        }
        try {
            final Object storage = dataStorageGet.invoke(null, world);
            if (storage == null) {
                return null;
            }
            final Object network = dataStorageGetNetwork.invoke(storage, networkUuid);
            if (network == null) {
                return null;
            }
            final Object sendPos = networkGetSendPos.invoke(network);
            if (sendPos == null) {
                return null;
            }
            final Object dim = blockPosDimGetDimension.invoke(sendPos);
            return dim instanceof Integer ? (Integer) dim : null;
        } catch (final Throwable t) {
            if (!reflectionFailed) {
                reflectionFailed = true;
                AppliedCompatibility.LOGGER.warn("Failed to inspect YM-Additions network head dimension", t);
            }
            return null;
        }
    }

    private static boolean ensureReflectionInitialized() {
        if (reflectionInitialized) {
            return !reflectionFailed;
        }
        synchronized (YmAdditionsGuardHelper.class) {
            if (reflectionInitialized) {
                return !reflectionFailed;
            }
            try {
                final Class<?> dataStorageClass = Class.forName("com.xinyihl.ymadditions.common.data.DataStorage");
                final Class<?> networkClass = Class.forName("com.xinyihl.ymadditions.api.entity.Network");
                final Class<?> blockPosDimClass = Class.forName("com.xinyihl.ymadditions.common.utils.BlockPosDim");

                dataStorageGet = dataStorageClass.getMethod("get", World.class);
                dataStorageGetNetwork = dataStorageClass.getMethod("getNetwork", UUID.class);
                networkGetSendPos = networkClass.getMethod("getSendPos");
                blockPosDimGetDimension = blockPosDimClass.getMethod("getDimension");
                reflectionFailed = false;
            } catch (final Throwable t) {
                reflectionFailed = true;
                AppliedCompatibility.LOGGER.warn("Unable to bind YM-Additions DataStorage reflection handles", t);
            } finally {
                reflectionInitialized = true;
            }
            return !reflectionFailed;
        }
    }
}
