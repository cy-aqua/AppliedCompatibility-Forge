package github.formlessdragon.appcompat.bridge.enderioae;

import ae2.api.networking.IGridNode;
import ae2.api.networking.IInWorldGridNodeHost;
import ae2.api.util.AECableType;
import crazypants.enderio.base.conduit.ConnectionMode;
import crazypants.enderio.conduit.me.conduit.IMEConduit;
import crazypants.enderio.conduit.me.conduit.MEConduit;
import crazypants.enderio.conduits.conduit.TileConduitBundle;
import net.minecraft.util.EnumFacing;

/**
 * Exposes an EnderIO ME conduit to the new AE in-world grid node discovery through {@code AECapabilities}.
 */
public final class EnderIOInWorldGridNodeHostAdapter implements IInWorldGridNodeHost {

    private final TileConduitBundle bundle;

    public EnderIOInWorldGridNodeHostAdapter(final TileConduitBundle bundle) {
        this.bundle = bundle;
    }

    @Override
    public IGridNode getGridNode(final EnumFacing dir) {
        final MEConduit conduit = conduit();
        if (conduit == null) {
            return null;
        }
        final boolean hasDirection = dir != null;
        final boolean disabled = hasDirection && conduit.getConnectionMode(dir) == ConnectionMode.DISABLED;
        final boolean connected = hasDirection && conduit.isConnectedTo(dir);
        if (!EnderIOCompatibilityPolicy.shouldExposeNodeForSide(true, hasDirection, disabled, connected)) {
            return null;
        }
        final appeng.api.networking.IGridNode legacyNode = conduit.getGridNode();
        if (legacyNode == null) {
            return null;
        }
        if (legacyNode instanceof EnderIOLegacyGridNode enderIONode) {
            return enderIONode.newNode();
        }
        throw new IllegalStateException("Unexpected EnderIO ME conduit grid node " + legacyNode.getClass().getName());
    }

    @Override
    public AECableType getCableConnectionType(final EnumFacing dir) {
        final MEConduit conduit = conduit();
        if (conduit == null) {
            return AECableType.NONE;
        }
        final boolean hasDirection = dir != null;
        final boolean disabled = hasDirection && conduit.getConnectionMode(dir) == ConnectionMode.DISABLED;
        final boolean connected = hasDirection && conduit.isConnectedTo(dir);
        return EnderIOCompatibilityPolicy.cableConnectionType(
            true, hasDirection, disabled, connected, conduit.isDense());
    }

    private MEConduit conduit() {
        if (this.bundle == null) {
            return null;
        }
        final IMEConduit conduit = this.bundle.getConduit(IMEConduit.class);
        if (conduit == null) {
            return null;
        }
        if (conduit instanceof MEConduit meConduit) {
            return meConduit;
        }
        throw new IllegalStateException("Unexpected EnderIO ME conduit implementation " + conduit.getClass().getName());
    }
}
