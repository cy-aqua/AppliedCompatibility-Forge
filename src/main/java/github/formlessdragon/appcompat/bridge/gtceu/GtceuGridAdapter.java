package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.networking.storage.IStorageService;
import ae2.api.storage.IStorageProvider;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridCache;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.events.MENetworkEvent;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.util.IReadOnlyCollection;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class GtceuGridAdapter implements IGrid {

    private final ae2.api.networking.IGrid grid;

    public GtceuGridAdapter(final ae2.api.networking.IGrid grid) {
        this.grid = grid;
    }

    @Override
    public MENetworkEvent postEvent(final MENetworkEvent ev) {
        if (ev instanceof appeng.api.networking.events.MENetworkCraftingPatternChange change
            && change.getNode() instanceof GtceuGridNodeAdapter adapter) {
            this.grid.getCraftingService().refreshNodeCraftingProvider(adapter.unwrap());
        } else if (ev instanceof MENetworkCellArrayUpdate) {
            final IStorageService storageService = this.grid.getStorageService();
            if (storageService != null) {
                final Iterable<ae2.api.networking.IGridNode> nodes = this.grid.getNodes();
                if (nodes != null) {
                    for (final ae2.api.networking.IGridNode node : nodes) {
                        if (node != null && node.getService(IStorageProvider.class) instanceof LegacyStorageProvider) {
                            storageService.refreshNodeStorageProvider(node);
                        }
                    }
                }
                storageService.invalidateCache();
            }
        }
        return ev;
    }

    @Override
    public IGridCache getCache(final Class<? extends IGridCache> iface) {
        if (iface == IStorageGrid.class) {
            return new GtceuStorageGridAdapter(this.grid.getStorageService(), this.grid.getEnergyService());
        }
        if (iface == IEnergyGrid.class) {
            return new GtceuEnergyGridAdapter(this.grid.getEnergyService());
        }
        throw new IllegalArgumentException("Unsupported GTCEu old AE grid cache " + iface.getName());
    }

    @Override
    public IReadOnlyCollection<IGridNode> getNodes() {
        final List<IGridNode> wrapped = new ArrayList<>();
        final Iterable<ae2.api.networking.IGridNode> rawNodes = this.grid.getNodes();
        if (rawNodes != null) {
            for (final ae2.api.networking.IGridNode node : rawNodes) {
                if (node != null) {
                    wrapped.add(new GtceuGridNodeAdapter(node));
                }
            }
        }
        return new ReadOnlyNodeCollection(wrapped);
    }

    public ae2.api.networking.IGrid unwrap() {
        return this.grid;
    }

    private static final class ReadOnlyNodeCollection implements IReadOnlyCollection<IGridNode> {
        private final List<IGridNode> nodes;

        private ReadOnlyNodeCollection(final List<IGridNode> nodes) {
            this.nodes = nodes;
        }

        @Override
        public int size() {
            return this.nodes.size();
        }

        @Override
        public boolean isEmpty() {
            return this.nodes.isEmpty();
        }

        @Override
        public boolean contains(final Object node) {
            return this.nodes.contains(node);
        }

        @Override
        public Iterator<IGridNode> iterator() {
            return this.nodes.iterator();
        }
    }
}
