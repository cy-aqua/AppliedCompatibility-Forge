package github.formlessdragon.appcompat.bridge.enderioae;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridCache;
import appeng.api.networking.IGridNode;
import appeng.api.networking.events.MENetworkEvent;
import appeng.api.util.IReadOnlyCollection;

import java.util.ArrayList;
import java.util.List;

public final class EnderIOLegacyGrid implements IGrid {

    private final EnderIOLegacyGridNode node;

    public EnderIOLegacyGrid(final EnderIOLegacyGridNode node) {
        this.node = node;
    }

    @Override
    public MENetworkEvent postEvent(final MENetworkEvent ev) {
        this.node.access().appcompat$gridChanged();
        return ev;
    }

    @Override
    public IGridCache getCache(final Class<? extends IGridCache> iface) {
        throw new IllegalArgumentException("EnderIO ME conduit does not expose old AE grid cache " + iface.getName());
    }

    @Override
    public IReadOnlyCollection<IGridNode> getNodes() {
        final ae2.api.networking.IGridNode localNode = this.node.newNode();
        final List<IGridNode> nodes = new ArrayList<>();
        if (localNode == null) {
            return new EnderIOReadOnlyCollection<>(nodes);
        }
        final Iterable<ae2.api.networking.IGridNode> rawNodes = localNode.grid().getNodes();
        if (rawNodes != null) {
            for (final ae2.api.networking.IGridNode rawNode : rawNodes) {
                if (rawNode == null) {
                    continue;
                }
                nodes.add(rawNode == localNode ? this.node : new EnderIOLegacyExternalGridNode(rawNode));
            }
        }
        return new EnderIOReadOnlyCollection<>(nodes);
    }
}
