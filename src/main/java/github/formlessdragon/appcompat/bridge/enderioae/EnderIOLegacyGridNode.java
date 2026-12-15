package github.formlessdragon.appcompat.bridge.enderioae;

import ae2.api.networking.GridHelper;
import ae2.api.networking.IManagedGridNode;
import ae2.api.util.AEColor;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridVisitor;
import appeng.api.util.AEPartLocation;
import appeng.api.util.IReadOnlyCollection;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Legacy {@link IGridNode} facade backed by the new AE managed grid node.
 */
public final class EnderIOLegacyGridNode implements IGridNode {

    private static final String TAG_NAME = "appcompat_enderio_me_conduit";

    private final IGridBlock gridBlock;
    private final EnderIOGridBlockAccess access;
    private final EnderIOLegacyGrid grid;
    private final IManagedGridNode managedNode;
    private final EnumSet<GridFlags> initialFlags;
    private NBTTagCompound pendingNodeNbt;
    private int playerId = -1;
    private boolean createScheduled;
    private boolean connectionRefreshRequested;
    private boolean destroyed;

    public EnderIOLegacyGridNode(final IGridBlock gridBlock, final EnderIOGridBlockAccess access) {
        this.gridBlock = Objects.requireNonNull(gridBlock, "gridBlock");
        this.access = Objects.requireNonNull(access, "access");
        this.grid = new EnderIOLegacyGrid(this);
        final EnumSet<GridFlags> suppliedFlags = access.appcompat$legacyFlags();
        this.initialFlags = suppliedFlags == null || suppliedFlags.isEmpty()
            ? EnumSet.noneOf(GridFlags.class)
            : EnumSet.copyOf(suppliedFlags);
        final IManagedGridNode managed = GridHelper.createManagedNode(this, EnderIONodeListener.INSTANCE)
                                             .setTagName(TAG_NAME)
                                             .setInWorldNode(true)
                                             .setIdlePowerUsage(gridBlock.getIdlePowerUsage());
        final ItemStack visual = access.appcompat$visualItemStack();
        if (visual != null && !visual.isEmpty()) {
            managed.setVisualRepresentation(visual);
        }
        this.managedNode = managed;
        applyInitialGridBlockState();
    }

    public EnderIOGridBlockAccess access() {
        return this.access;
    }

    public ae2.api.networking.IGridNode newNode() {
        return this.managedNode.getNode();
    }

    @Override
    public IGrid getGrid() {
        return this.grid;
    }

    @Override
    public void beginVisit(final IGridVisitor visitor) {
        final ae2.api.networking.IGridNode node = requireNode();
        node.beginVisit(visited -> visitor.visitNode(visited == node ? this : new EnderIOLegacyExternalGridNode(visited)));
    }

    @Override
    public IGridHost getMachine() {
        return this.gridBlock.getMachine();
    }

    @Override
    public World getWorld() {
        return this.access.appcompat$world();
    }

    @Override
    public EnumSet<AEPartLocation> getConnectedSides() {
        final ae2.api.networking.IGridNode node = this.managedNode.getNode();
        final EnumSet<AEPartLocation> sides = EnumSet.noneOf(AEPartLocation.class);
        if (node != null) {
            for (final EnumFacing side : node.getConnectedSides()) {
                sides.add(AEPartLocation.fromFacing(side));
            }
        }
        return sides;
    }

    @Override
    public IReadOnlyCollection<IGridConnection> getConnections() {
        final ae2.api.networking.IGridNode node = this.managedNode.getNode();
        if (node == null) {
            return new EnderIOReadOnlyCollection<>(Collections.emptyList());
        }
        final List<IGridConnection> connections = new ArrayList<>(node.getConnections().size());
        for (final ae2.api.networking.IGridConnection connection : node.getConnections()) {
            connections.add(new EnderIOLegacyGridConnection(connection, node, this));
        }
        return new EnderIOReadOnlyCollection<>(connections);
    }

    @Override
    public boolean meetsChannelRequirements() {
        final ae2.api.networking.IGridNode node = this.managedNode.getNode();
        return node != null && node.meetsChannelRequirements();
    }

    @Override
    public boolean hasFlag(final GridFlags flag) {
        final ae2.api.networking.IGridNode node = this.managedNode.getNode();
        return node != null && node.hasFlag(EnderIOCompatibilityPolicy.toNewFlag(flag));
    }

    @Override
    public int getPlayerID() {
        return this.playerId;
    }

    @Override
    public void loadFromNBT(final String name, final NBTTagCompound data) {
        if (data != null && data.hasKey(name)) {
            final NBTTagCompound nodeTag = data.getCompoundTag(name);
            this.managedNode.loadFromNBT(nodeTag);
            if (this.managedNode.getNode() == null) {
                this.pendingNodeNbt = nodeTag.copy();
            } else {
                this.pendingNodeNbt = null;
            }
        }
    }

    @Override
    public void saveToNBT(final String name, final NBTTagCompound data) {
        if (data == null) {
            return;
        }
        final NBTTagCompound nodeTag = new NBTTagCompound();
        if (this.managedNode.getNode() != null) {
            this.managedNode.saveToNBT(nodeTag);
        } else if (this.pendingNodeNbt != null) {
            // The managed node has not been created by the first tick yet: preserve read pending data.
            nodeTag.merge(this.pendingNodeNbt.copy());
        }
        data.setTag(name, nodeTag);
    }

    @Override
    public void setPlayerID(final int playerId) {
        this.playerId = playerId;
        this.managedNode.setOwningPlayerId(playerId);
    }

    @Override
    public void updateState() {
        if (this.destroyed) {
            return;
        }
        applyRuntimeGridBlockState();
        if (this.managedNode.isReady()) {
            if (this.connectionRefreshRequested) {
                refreshConnections();
            }
            return;
        }
        if (this.createScheduled) {
            return;
        }
        final World world = this.access.appcompat$world();
        final BlockPos pos = this.access.appcompat$pos();
        if (world == null || pos == null || world.isRemote) {
            return;
        }
        final TileEntity tile = world.getTileEntity(pos);
        if (tile == null) {
            return;
        }
        this.createScheduled = true;
        GridHelper.onFirstTick(tile, ignored -> {
            this.createScheduled = false;
            if (this.destroyed || this.managedNode.isReady()) {
                this.refreshConnections();
                return;
            }
            final World currentWorld = this.access.appcompat$world();
            final BlockPos currentPos = this.access.appcompat$pos();
            if (currentWorld instanceof WorldServer serverWorld && currentPos != null) {
                this.managedNode.create(serverWorld, currentPos);
                if (this.managedNode.getNode() != null) {
                    this.pendingNodeNbt = null;
                }
            }
            this.refreshConnections();
        });
    }

    public void refreshConnections() {
        if (this.destroyed) {
            return;
        }
        this.connectionRefreshRequested = true;
        if (!this.managedNode.isReady()) {
            return;
        }
        this.connectionRefreshRequested = false;
        // GridNode.setGridColor always calls updateState(), so this forces an in-world connection rescan.
        this.managedNode.setGridColor(AEColor.TRANSPARENT);
    }

    @Override
    public void destroy() {
        if (!this.destroyed) {
            this.destroyed = true;
            this.managedNode.destroy();
        }
    }

    @Override
    public boolean isActive() {
        return this.managedNode.isActive();
    }

    @Override
    public boolean isPowered() {
        return this.managedNode.isPowered();
    }

    @Override
    public IGridBlock getGridBlock() {
        return this.gridBlock;
    }

    private ae2.api.networking.IGridNode requireNode() {
        final ae2.api.networking.IGridNode node = this.managedNode.getNode();
        if (node == null) {
            throw new IllegalStateException("EnderIO ME conduit node is not ready");
        }
        return node;
    }

    private void applyInitialGridBlockState() {
        final ae2.api.networking.GridFlags[] newFlags = EnderIOCompatibilityPolicy.remapFlags(this.initialFlags)
            .toArray(new ae2.api.networking.GridFlags[0]);
        this.managedNode.setFlags(newFlags);
        applyRuntimeGridBlockState();
    }

    private void applyRuntimeGridBlockState() {
        final EnumSet<GridFlags> currentFlags = this.access.appcompat$legacyFlags();
        final EnumSet<GridFlags> normalized = currentFlags == null || currentFlags.isEmpty()
            ? EnumSet.noneOf(GridFlags.class)
            : currentFlags;
        if (!normalized.equals(this.initialFlags)) {
            throw new IllegalStateException(
                "EnderIO ME conduit changed immutable AE grid flags from " + this.initialFlags + " to "
                    + normalized);
        }
        final EnumSet<EnumFacing> sides = this.access.appcompat$connectableSides();
        this.managedNode.setExposedOnSides(sides == null ? EnumSet.noneOf(EnumFacing.class) : sides);
        this.managedNode.setIdlePowerUsage(this.gridBlock.getIdlePowerUsage());
        final ItemStack visual = this.access.appcompat$visualItemStack();
        if (visual != null && !visual.isEmpty()) {
            this.managedNode.setVisualRepresentation(visual);
        }
    }
}
