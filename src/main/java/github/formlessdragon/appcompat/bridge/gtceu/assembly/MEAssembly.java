package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.AEApi;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.channels.IFluidStorageChannel;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.metatileentity.multiblock.IMultiblockAbilityPart;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityAEHostablePart;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.IItemHandlerModifiable;

abstract class MEAssembly extends MetaTileEntityAEHostablePart<IAEItemStack>
        implements IMultiblockAbilityPart<IItemHandlerModifiable> {
    private boolean enabled = true;
    private final boolean output;

    MEAssembly(ResourceLocation id, boolean output) {
        super(id, 4, output, IItemStorageChannel.class);
        this.output = output;
    }

    final String networkStatus() {
        return new TextComponentTranslation(isOnline()
            ? "gregtech.gui.me_network.online"
            : "gregtech.gui.me_network.offline").getUnformattedText();
    }

    @Override
    public void update() {
        super.update();
        if (getWorld().isRemote) return;
        AENetworkProxy proxy = getProxy();
        if (proxy != null && updateMEStatus() && enabled && shouldSyncME()) {
            try {
                sync(storage(proxy));
            } catch (GridAccessException offline) {
                // A grid split between the status check and lookup leaves both buffers intact.
            }
        }
    }

    // The legacy bridge raises this checked exception through the original binary ABI.
    private static IStorageGrid storage(AENetworkProxy proxy) throws GridAccessException {
        return proxy.getStorage();
    }

    final void sync(IStorageGrid grid) {
        var channels = AEApi.instance().storage();
        transfer(grid.getInventory(channels.getStorageChannel(IItemStorageChannel.class)),
                 grid.getInventory(channels.getStorageChannel(IFluidStorageChannel.class)));
    }

    abstract void transfer(IMEMonitor<IAEItemStack> items, IMEMonitor<IAEFluidStack> fluids);
    final boolean editable(net.minecraft.entity.player.EntityPlayer player) {
        return isValid() && player.world == getWorld() && player.getDistanceSq(getPos()) <= 64
            && player.canPlayerEdit(getPos(), getFrontFacing(), player.getHeldItemMainhand());
    }

    @Override public boolean canPartShare() { return true; }

    abstract void save(NBTTagCompound tag);
    abstract void restore(NBTTagCompound tag);

    @Override public boolean isWorkingEnabled() { return enabled; }

    @Override
    public void setWorkingEnabled(boolean value) {
        enabled = value;
        if (getWorld() != null && !getWorld().isRemote) {
            markDirty();
            writeCustomData(GregtechDataCodes.WORKING_ENABLED, buf -> buf.writeBoolean(value));
        }
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing side) {
        if (capability == GregtechTileCapabilities.CAPABILITY_CONTROLLABLE) return GregtechTileCapabilities.CAPABILITY_CONTROLLABLE.cast(this);
        return super.getCapability(capability, side);
    }

    @Override public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeBoolean(enabled);
    }

    @Override public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        enabled = buf.readBoolean();
    }

    @Override public void receiveCustomData(int id, PacketBuffer buf) {
        super.receiveCustomData(id, buf);
        if (id == GregtechDataCodes.WORKING_ENABLED) enabled = buf.readBoolean();
    }

    @Override protected boolean shouldSerializeInventories() { return false; }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setBoolean("WorkingEnabled", enabled);
        save(tag);
        return tag;
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        enabled = !tag.hasKey("WorkingEnabled") || tag.getBoolean("WorkingEnabled");
        restore(tag);
    }

    // Carry remaining stock on the GT machine drop. Never inject it again from onRemoval.
    @Override public void writeItemStackData(NBTTagCompound data) {
        super.writeItemStackData(data);
        NBTTagCompound contents = new NBTTagCompound();
        save(contents);
        data.setTag("Assembly", contents);
    }

    @Override public void initFromItemStackData(NBTTagCompound data) {
        super.initFromItemStackData(data);
        if (data.hasKey("Assembly", 10)) restore(data.getCompoundTag("Assembly"));
    }

    @Override @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState state, Matrix4 matrix, IVertexOperation[] pipeline) {
        super.renderMetaTileEntity(state, matrix, pipeline);
        if (shouldRenderOverlay()) {
            (output ? AssemblyTextures.OUTPUT : AssemblyTextures.INPUT)
                .renderSided(getFrontFacing(), state, matrix, pipeline);
        }
    }
}
