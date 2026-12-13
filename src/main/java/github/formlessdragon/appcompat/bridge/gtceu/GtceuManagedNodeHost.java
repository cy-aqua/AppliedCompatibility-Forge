package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.networking.GridHelper;
import ae2.api.networking.IGridNode;
import ae2.api.networking.IGridNodeListener;
import ae2.api.networking.IManagedGridNode;
import appeng.me.helpers.IGridProxyable;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class GtceuManagedNodeHost {
    private static final org.apache.logging.log4j.Logger LOGGER =
        org.apache.logging.log4j.LogManager.getLogger(GtceuManagedNodeHost.class);

    private static final IGridNodeListener<GtceuManagedNodeHost> NODE_LISTENER = new NodeListener();

    private final IGridProxyable host;
    private IManagedGridNode node;
    private boolean externalNode;
    private boolean destroyed;
    private boolean warned;
    private boolean craftingRegistered;

    public GtceuManagedNodeHost(final IGridProxyable host, final String tagName) {
        this.host = host;
        this.node = GridHelper.createManagedNode(this, NODE_LISTENER).setTagName(tagName).setInWorldNode(true);
    }

    public IManagedGridNode node() {
        return this.node;
    }

    /**
     * Share a tile-owned node with the legacy proxy. The tile keeps its listener, services and lifecycle.
     * In particular, a queued legacy onReady callback must not create a second world endpoint.
     */
    public void useExternalNode(final IManagedGridNode node) {
        java.util.Objects.requireNonNull(node, "node");
        if (this.node != node && !this.externalNode) {
            this.node.destroy();
        }
        this.node = node;
        this.externalNode = true;
    }

    public boolean ownsNodeLifecycle() {
        return !this.externalNode;
    }

    public void create() {
        if (this.externalNode || this.destroyed || this.node.isReady()) {
            return;
        }
        final World world = world();
        final BlockPos pos = pos();
        if (world == null || pos == null) {
            throw new IllegalStateException("GTCEu ME host has no world or position");
        }
        this.registerCraftingProvider();
        this.node.create(world, pos);
    }

    /** Retries node creation when the machine only gets its world position after onReady. */
    private void tryEnsureCreated() {
        if (this.externalNode || this.destroyed || this.node.isReady()) {
            return;
        }
        final World world = this.world();
        final BlockPos pos = this.pos();
        if (!(world instanceof net.minecraft.world.WorldServer) || pos == null || world.isRemote) {
            return;
        }
        try {
            this.registerCraftingProvider();
            this.node.create(world, pos);
        } catch (RuntimeException failure) {
            if (!this.warned) {
                this.warned = true;
                LOGGER.warn("GTCEu ME host could not create its grid node at {}", pos, failure);
            }
        }
    }

    private void registerCraftingProvider() {
        if (this.craftingRegistered || this.externalNode) return;
        final TileEntity tile = world().getTileEntity(pos());
        if (tile == null || !tile.getClass().getName().equals("gregtech.api.metatileentity.MetaTileEntityHolder")) return;
        try {
            Object machine = tile.getClass().getMethod("getMetaTileEntity").invoke(tile);
            if (machine == null) return;
            this.registerMachineServices(tile, machine);
            this.craftingRegistered = true;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot inspect GTCEu crafting provider", failure);
        }
    }

    void registerMachineServices(final TileEntity tile, final Object machine) {
        if (machine instanceof appeng.api.networking.crafting.ICraftingProvider provider) {
            this.node.addService(ae2.api.networking.crafting.ICraftingProvider.class,
                new LegacyCraftingProvider(this::world, provider));
        }
        if (machine instanceof appeng.api.storage.ICellProvider cellProvider) {
            this.node.addService(ae2.api.storage.IStorageProvider.class,
                new LegacyStorageProvider(cellProvider, machine.getClass().getSimpleName()));
        }
        if (GtceuPatternHatchContainer.isPatternInputHatch(machine)) {
            this.node.addService(ae2.helpers.patternprovider.PatternContainer.class,
                new GtceuPatternHatchContainer(this.node, tile, machine));
        }
    }

    public void destroy() {
        if (!this.externalNode && !this.destroyed) {
            this.destroyed = true;
            this.node.destroy();
        }
    }

    public void load(final NBTTagCompound data) {
        if (!this.externalNode) {
            this.node.loadFromNBT(data);
        }
    }

    public void save(final NBTTagCompound data) {
        if (!this.externalNode) {
            this.node.saveToNBT(data);
        }
    }

    public IGridNode newNode() {
        this.tryEnsureCreated();
        return this.node.getNode();
    }

    public World world() {
        return this.host.getLocation().getWorld();
    }

    public BlockPos pos() {
        return this.host.getLocation().getPos();
    }

    private static final class NodeListener implements IGridNodeListener<GtceuManagedNodeHost> {

        @Override
        public void onSaveChanges(final GtceuManagedNodeHost nodeOwner, final IGridNode node) {
            final World world = nodeOwner.world();
            final BlockPos pos = nodeOwner.pos();
            if (world == null || pos == null) {
                throw new IllegalStateException("GTCEu ME host cannot save without world or position");
            }
            final TileEntity tile = world.getTileEntity(pos);
            if (tile == null) {
                throw new IllegalStateException("GTCEu ME host tile is missing at " + pos);
            }
            tile.markDirty();
        }

        @Override
        public void onStateChanged(final GtceuManagedNodeHost nodeOwner, final IGridNode node, final State state) {
            nodeOwner.host.gridChanged();
        }

        @Override
        public void onGridChanged(final GtceuManagedNodeHost nodeOwner, final IGridNode node) {
            nodeOwner.host.gridChanged();
        }
    }
}
