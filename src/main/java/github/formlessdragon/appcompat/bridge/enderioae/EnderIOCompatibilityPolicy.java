package github.formlessdragon.appcompat.bridge.enderioae;

import ae2.api.util.AECableType;

import java.util.EnumSet;

/**
 * Pure decision helpers shared by the EnderIO ME conduit bridge and its offline contract tests.
 */
public final class EnderIOCompatibilityPolicy {

    private EnderIOCompatibilityPolicy() {
    }

    public static ae2.api.networking.GridFlags toNewFlag(final appeng.api.networking.GridFlags flag) {
        if (flag == null) {
            throw new IllegalArgumentException("Legacy AE grid flag is required");
        }
        return switch (flag) {
            case REQUIRE_CHANNEL, REQUIRE_CHANNEL_POWER -> ae2.api.networking.GridFlags.REQUIRE_CHANNEL;
            case COMPRESSED_CHANNEL -> ae2.api.networking.GridFlags.COMPRESSED_CHANNEL;
            case CANNOT_CARRY -> ae2.api.networking.GridFlags.CANNOT_CARRY;
            case DENSE_CAPACITY -> ae2.api.networking.GridFlags.DENSE_CAPACITY;
            case MULTIBLOCK -> ae2.api.networking.GridFlags.MULTIBLOCK;
        };
    }

    /**
     * Maps EnderIO's legacy grid flags to the new AE grid flags. EnderIO's regular ME conduit reports no flags at
     * all, so a pass-through node is marked PREFERRED to keep AE pathing in the cable queue just like cable parts.
     */
    public static EnumSet<ae2.api.networking.GridFlags> remapFlags(
            final EnumSet<appeng.api.networking.GridFlags> legacyFlags) {
        final EnumSet<ae2.api.networking.GridFlags> mapped = EnumSet.noneOf(ae2.api.networking.GridFlags.class);
        if (legacyFlags != null) {
            for (final appeng.api.networking.GridFlags flag : legacyFlags) {
                mapped.add(toNewFlag(flag));
            }
        }
        if (mapped.isEmpty()) {
            mapped.add(ae2.api.networking.GridFlags.PREFERRED);
        }
        return mapped;
    }

    /**
     * Whether the conduit may expose its grid node for a side queried by the new AE in-world discovery.
     */
    public static boolean shouldExposeNodeForSide(final boolean hasConduit, final boolean hasDirection,
                                                  final boolean disabled, final boolean connected) {
        if (!hasConduit) {
            return false;
        }
        return !hasDirection || !disabled && connected;
    }

    /**
     * Cable type advertised to the new AE cable bus/rendering code. Unconnected or disabled sides must stay NONE,
     * otherwise the new AE cable would render a live connection stub towards a side the conduit has not joined.
     */
    public static AECableType cableConnectionType(final boolean hasConduit, final boolean hasDirection,
                                                  final boolean disabled, final boolean connected,
                                                  final boolean dense) {
        if (!hasConduit || !hasDirection || disabled || !connected) {
            return AECableType.NONE;
        }
        return dense ? AECableType.DENSE_SMART : AECableType.SMART;
    }

    /**
     * EnderIO may build an external connection when the adjacent block exposes a usable in-world grid host.
     */
    public static boolean canConnectToModernHost(final boolean hasHost, final AECableType neighborCableType) {
        return hasHost && neighborCableType != null && neighborCableType != AECableType.NONE;
    }

    /**
     * Gate shared by {@code AppCompatMixinDecisions} and its tests.
     */
    public static boolean shouldApplyEnderIOAEMixin(final boolean enabled, final boolean modLoaded) {
        return enabled && modLoaded;
    }
}
