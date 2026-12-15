package github.formlessdragon.appcompat.bridge.enderioae;

import ae2.api.util.AECableType;
import appeng.api.networking.GridFlags;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnderIOCompatibilityPolicyTest {

    @Test
    void regularConduitIsRemappedToPreferredPassThroughNode() {
        final EnumSet<ae2.api.networking.GridFlags> mapped =
            EnderIOCompatibilityPolicy.remapFlags(EnumSet.noneOf(GridFlags.class));
        assertEquals(EnumSet.of(ae2.api.networking.GridFlags.PREFERRED), mapped);
        assertEquals(
            EnumSet.of(ae2.api.networking.GridFlags.PREFERRED),
            EnderIOCompatibilityPolicy.remapFlags(null)
        );
    }

    @Test
    void denseConduitKeepsDenseCapacityWithoutPreferred() {
        assertEquals(
            EnumSet.of(ae2.api.networking.GridFlags.DENSE_CAPACITY),
            EnderIOCompatibilityPolicy.remapFlags(EnumSet.of(GridFlags.DENSE_CAPACITY))
        );
        assertEquals(
            EnumSet.of(ae2.api.networking.GridFlags.DENSE_CAPACITY, ae2.api.networking.GridFlags.MULTIBLOCK),
            EnderIOCompatibilityPolicy.remapFlags(EnumSet.of(GridFlags.DENSE_CAPACITY, GridFlags.MULTIBLOCK))
        );
    }

    @Test
    void allLegacyFlagsMapToTheirNewAeCounterparts() {
        final EnumSet<GridFlags> legacy = EnumSet.allOf(GridFlags.class);
        final EnumSet<ae2.api.networking.GridFlags> mapped = EnderIOCompatibilityPolicy.remapFlags(legacy);
        assertEquals(EnumSet.of(
            ae2.api.networking.GridFlags.REQUIRE_CHANNEL,
            ae2.api.networking.GridFlags.COMPRESSED_CHANNEL,
            ae2.api.networking.GridFlags.CANNOT_CARRY,
            ae2.api.networking.GridFlags.DENSE_CAPACITY,
            ae2.api.networking.GridFlags.MULTIBLOCK
        ), mapped);
        assertFalse(mapped.contains(ae2.api.networking.GridFlags.PREFERRED));

        assertEquals(
            ae2.api.networking.GridFlags.REQUIRE_CHANNEL,
            EnderIOCompatibilityPolicy.toNewFlag(GridFlags.REQUIRE_CHANNEL)
        );
        assertEquals(
            ae2.api.networking.GridFlags.REQUIRE_CHANNEL,
            EnderIOCompatibilityPolicy.toNewFlag(GridFlags.REQUIRE_CHANNEL_POWER)
        );
        assertEquals(
            ae2.api.networking.GridFlags.COMPRESSED_CHANNEL,
            EnderIOCompatibilityPolicy.toNewFlag(GridFlags.COMPRESSED_CHANNEL)
        );
        assertEquals(
            ae2.api.networking.GridFlags.CANNOT_CARRY,
            EnderIOCompatibilityPolicy.toNewFlag(GridFlags.CANNOT_CARRY)
        );
        assertEquals(
            ae2.api.networking.GridFlags.DENSE_CAPACITY,
            EnderIOCompatibilityPolicy.toNewFlag(GridFlags.DENSE_CAPACITY)
        );
        assertEquals(
            ae2.api.networking.GridFlags.MULTIBLOCK,
            EnderIOCompatibilityPolicy.toNewFlag(GridFlags.MULTIBLOCK)
        );
    }

    @Test
    void adapterOnlyExposesConnectedEnabledSidesAsCableType() {
        assertEquals(AECableType.NONE,
            EnderIOCompatibilityPolicy.cableConnectionType(false, true, false, true, false));
        assertEquals(AECableType.NONE,
            EnderIOCompatibilityPolicy.cableConnectionType(true, false, false, true, false));
        assertEquals(AECableType.NONE,
            EnderIOCompatibilityPolicy.cableConnectionType(true, true, true, true, false));
        assertEquals(AECableType.NONE,
            EnderIOCompatibilityPolicy.cableConnectionType(true, true, false, false, false));
        assertEquals(AECableType.SMART,
            EnderIOCompatibilityPolicy.cableConnectionType(true, true, false, true, false));
        assertEquals(AECableType.DENSE_SMART,
            EnderIOCompatibilityPolicy.cableConnectionType(true, true, false, true, true));
    }

    @Test
    void adapterNodeExposureRequiresConduitAndConnectedSide() {
        assertFalse(EnderIOCompatibilityPolicy.shouldExposeNodeForSide(false, true, false, true));
        assertTrue(EnderIOCompatibilityPolicy.shouldExposeNodeForSide(true, false, true, false));
        assertFalse(EnderIOCompatibilityPolicy.shouldExposeNodeForSide(true, true, true, true));
        assertFalse(EnderIOCompatibilityPolicy.shouldExposeNodeForSide(true, true, false, false));
        assertTrue(EnderIOCompatibilityPolicy.shouldExposeNodeForSide(true, true, false, true));
    }

    @Test
    void modernHostPredicateRequiresUsableCableType() {
        assertFalse(EnderIOCompatibilityPolicy.canConnectToModernHost(false, AECableType.SMART));
        assertFalse(EnderIOCompatibilityPolicy.canConnectToModernHost(true, null));
        assertFalse(EnderIOCompatibilityPolicy.canConnectToModernHost(true, AECableType.NONE));
        assertTrue(EnderIOCompatibilityPolicy.canConnectToModernHost(true, AECableType.SMART));
        assertTrue(EnderIOCompatibilityPolicy.canConnectToModernHost(true, AECableType.DENSE_SMART));
    }

    @Test
    void mixinGateRequiresConfigAndLoadedMod() {
        assertFalse(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(false, false));
        assertFalse(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(false, true));
        assertFalse(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(true, false));
        assertTrue(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(true, true));
    }

    @Test
    void readOnlyCollectionWrapsExpectedElements() {
        final List<String> values = new ArrayList<>();
        values.add("a");
        values.add("b");
        final EnderIOReadOnlyCollection<String> collection = new EnderIOReadOnlyCollection<>(values);
        assertEquals(2, collection.size());
        assertFalse(collection.isEmpty());
        assertTrue(collection.contains("b"));
        assertFalse(collection.contains("c"));
        final List<String> seen = new ArrayList<>();
        for (final String value : collection) {
            seen.add(value);
        }
        assertEquals(values, seen);
    }
}
