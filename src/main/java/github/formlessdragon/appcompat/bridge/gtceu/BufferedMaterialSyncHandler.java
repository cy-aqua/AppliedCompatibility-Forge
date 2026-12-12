package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * MUI2 {@link SyncHandler} for the Buffered Materials popup panel.
 * <p>
 * Performance guarantees:
 * <ul>
 *     <li>Zero work while unsubscribed (UI or popup closed): {@link #detectAndSendChanges(boolean)}
 *     returns immediately without touching any pattern slots.</li>
 *     <li>While subscribed (popup open): sends an initial snapshot immediately, then scans at most
 *     once every {@link #THROTTLE_TICKS} (10) server ticks and transmits only when
 *     {@link BufferedMaterialSnapshot#computeDigest()} changes.</li>
 *     <li>Closing or disposing the popup unsubscribes immediately.</li>
 * </ul>
 */
public class BufferedMaterialSyncHandler extends SyncHandler {

    public static final int SYNC_SNAPSHOT = 1;
    public static final int THROTTLE_TICKS = 10;

    private final Supplier<Object> hatchSupplier;
    private boolean subscribed;
    private boolean hasSentInitial;
    private boolean forceImmediate;
    private int ticksSinceLastScan;
    private long lastSentDigest;

    private BufferedMaterialSnapshot clientSnapshot = BufferedMaterialSnapshot.empty();
    private Consumer<BufferedMaterialSnapshot> clientListener;

    public BufferedMaterialSyncHandler(Supplier<Object> hatchSupplier) {
        this.hatchSupplier = hatchSupplier;
    }

    public void subscribe() {
        this.subscribed = true;
        this.hasSentInitial = false;
        this.forceImmediate = true;
        this.ticksSinceLastScan = 0;
    }

    public void unsubscribe() {
        this.subscribed = false;
        this.hasSentInitial = false;
        this.forceImmediate = false;
        this.ticksSinceLastScan = 0;
    }

    public boolean isSubscribed() {
        return subscribed;
    }

    /** Schedules an immediate snapshot scan and push on the next server tick if subscribed. */
    public void requestImmediateRefresh() {
        if (this.subscribed) {
            this.forceImmediate = true;
        }
    }

    public BufferedMaterialSnapshot getClientSnapshot() {
        return clientSnapshot;
    }

    public void setClientListener(Consumer<BufferedMaterialSnapshot> listener) {
        this.clientListener = listener;
    }

    @Override
    public void dispose() {
        unsubscribe();
        super.dispose();
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        BufferedMaterialSnapshot toSend = pollServerSnapshot(init);
        if (toSend != null) {
            syncToClient(SYNC_SNAPSHOT, buffer -> writeSnapshot(buffer, toSend));
        }
    }

    /**
     * Pure server-side polling state machine separated from network dispatch for deterministic unit testing.
     *
     * @return a snapshot to send to the client, or {@code null} if throttled, unsubscribed, or unchanged
     */
    public BufferedMaterialSnapshot pollServerSnapshot(boolean init) {
        if (!subscribed) {
            return null;
        }
        boolean mustSend = init || !hasSentInitial || forceImmediate;
        if (!mustSend) {
            ticksSinceLastScan++;
            if (ticksSinceLastScan < THROTTLE_TICKS) {
                return null;
            }
        }
        ticksSinceLastScan = 0;
        forceImmediate = false;

        Object hatch = hatchSupplier == null ? null : hatchSupplier.get();
        BufferedMaterialSnapshot snapshot = BufferedMaterialSnapshot.fromHatch(hatch);
        long digest = snapshot.computeDigest();
        if (!hasSentInitial || digest != lastSentDigest) {
            hasSentInitial = true;
            lastSentDigest = digest;
            return snapshot;
        }
        return null;
    }

    @Override
    public void readOnClient(int id, PacketBuffer buf) throws IOException {
        if (id != SYNC_SNAPSHOT) {
            return;
        }
        BufferedMaterialSnapshot snapshot = readSnapshot(buf);
        this.clientSnapshot = snapshot;
        Consumer<BufferedMaterialSnapshot> listener = this.clientListener;
        if (listener != null) {
            listener.accept(snapshot);
        }
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) throws IOException {
        // Strictly read-only sync handler: ignore any client-to-server packets.
    }

    public static void writeSnapshot(PacketBuffer buf, BufferedMaterialSnapshot snapshot) {
        BufferedMaterialSnapshot safe = snapshot == null ? BufferedMaterialSnapshot.empty() : snapshot;
        List<BufferedMaterialSnapshot.ItemEntry> items = safe.items();
        buf.writeVarInt(items.size());
        for (int i = 0; i < items.size(); i++) {
            BufferedMaterialSnapshot.ItemEntry entry = items.get(i);
            buf.writeItemStack(entry.sampleStack());
            buf.writeVarLong(entry.amount());
        }

        List<BufferedMaterialSnapshot.FluidEntry> fluids = safe.fluids();
        buf.writeVarInt(fluids.size());
        for (int i = 0; i < fluids.size(); i++) {
            BufferedMaterialSnapshot.FluidEntry entry = fluids.get(i);
            Fluid fluid = entry.fluid();
            String fluidName = fluid != null && fluid.getName() != null ? fluid.getName() : "";
            buf.writeString(fluidName);
            NBTTagCompound tag = entry.tagCopy();
            buf.writeBoolean(tag != null);
            if (tag != null) {
                buf.writeCompoundTag(tag);
            }
            buf.writeVarLong(entry.amountMb());
        }
    }

    public static BufferedMaterialSnapshot readSnapshot(PacketBuffer buf) throws IOException {
        int itemCount = Math.max(0, buf.readVarInt());
        List<BufferedMaterialSnapshot.ItemEntry> items = new ArrayList<>(itemCount);
        for (int i = 0; i < itemCount; i++) {
            ItemStack sample = buf.readItemStack();
            long amount = buf.readVarLong();
            BufferedMaterialSnapshot.ItemEntry entry = BufferedMaterialSnapshot.createItemEntry(sample, amount);
            if (entry != null) {
                items.add(entry);
            }
        }

        int fluidCount = Math.max(0, buf.readVarInt());
        List<BufferedMaterialSnapshot.FluidEntry> fluids = new ArrayList<>(fluidCount);
        for (int i = 0; i < fluidCount; i++) {
            String fluidName = buf.readString(256);
            boolean hasTag = buf.readBoolean();
            NBTTagCompound tag = hasTag ? buf.readCompoundTag() : null;
            long amountMb = buf.readVarLong();
            Fluid fluid = fluidName.isEmpty() ? null : FluidRegistry.getFluid(fluidName);
            BufferedMaterialSnapshot.FluidEntry entry = BufferedMaterialSnapshot.createFluidEntry(fluid, tag, amountMb);
            if (entry != null) {
                fluids.add(entry);
            }
        }

        return BufferedMaterialSnapshot.fromEntries(items, fluids);
    }
}
