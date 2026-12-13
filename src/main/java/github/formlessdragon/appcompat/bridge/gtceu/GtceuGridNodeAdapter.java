package github.formlessdragon.appcompat.bridge.gtceu;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.util.AECableType;
import appeng.api.util.AEPartLocation;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class GtceuGridNodeAdapter implements IGridNode {

    private final ae2.api.networking.IGridNode node;

    public GtceuGridNodeAdapter(final ae2.api.networking.IGridNode node) {
        this.node = node;
    }

    @Override
    public IGrid getGrid() {
        return new GtceuGridAdapter(this.node.grid());
    }

    @Override
    public IGridHost getMachine() {
        final Object owner = this.node.getOwner();
        if (owner instanceof IGridHost host) {
            return host;
        }
        if (owner instanceof GtceuManagedNodeHost managed) {
            final World world = managed.world();
            final BlockPos pos = managed.pos();
            if (world != null && pos != null) {
                final TileEntity tile = world.getTileEntity(pos);
                if (tile instanceof IGridHost tileHost) {
                    return tileHost;
                }
            }
        }
        return new NativeGridHostView(this);
    }

    @Override
    public void loadFromNBT(final String name, final NBTTagCompound data) {
        throw new UnsupportedOperationException("GTCEu grid node adapter does not own node NBT loading");
    }

    @Override
    public void saveToNBT(final String name, final NBTTagCompound data) {
        throw new UnsupportedOperationException("GTCEu grid node adapter does not own node NBT saving");
    }

    @Override
    public void setPlayerID(final int playerId) {
        throw new UnsupportedOperationException("GTCEu grid node owner is managed by AENetworkProxy");
    }

    @Override
    public void updateState() {
    }

    @Override
    public void destroy() {
        throw new UnsupportedOperationException("GTCEu grid node lifecycle is managed by AENetworkProxy");
    }

    @Override
    public boolean isActive() {
        return this.node.isActive();
    }

    @Override
    public boolean isPowered() {
        return this.node.isPowered();
    }

    public ae2.api.networking.IGridNode unwrap() {
        return this.node;
    }

    private static final class NativeGridHostView implements IGridHost {
        private final IGridNode node;

        private NativeGridHostView(final IGridNode node) {
            this.node = node;
        }

        @Override
        public IGridNode getGridNode(final AEPartLocation dir) {
            return this.node;
        }

        @Override
        public AECableType getCableConnectionType(final AEPartLocation dir) {
            return AECableType.NONE;
        }

        @Override
        public void securityBreak() {
        }
    }
}
