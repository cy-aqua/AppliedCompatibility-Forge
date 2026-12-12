package appeng.core.sync.packets;

import appeng.core.sync.AppEngPacket;
import github.formlessdragon.appcompat.bridge.gtceu.PatternMasterHighlightClientBridge;
import io.netty.buffer.ByteBuf;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Server-to-client packet instructing the client to highlight a pattern input master hatch at
 * {@code (dimensionId, x, y, z)} for {@code durationMs} milliseconds.
 * <p>
 * Registered on {@link appeng.core.sync.network.NetworkHandler} with discriminator {@code 3}
 * targeting {@link net.minecraftforge.fml.relauncher.Side#CLIENT}. Handling is delegated through
 * {@link PatternMasterHighlightClientBridge} so dedicated servers never touch client-only classes.
 */
public final class PacketHighlightPatternMaster extends AppEngPacket implements IMessage {

    private int dimensionId;
    private int x;
    private int y;
    private int z;
    private int durationMs;

    public PacketHighlightPatternMaster() {
    }

    public PacketHighlightPatternMaster(int dimensionId, int x, int y, int z, int durationMs) {
        this.dimensionId = dimensionId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.durationMs = Math.max(0, durationMs);
    }

    public PacketHighlightPatternMaster(int dimensionId, BlockPos pos, int durationMs) {
        this(dimensionId, pos.getX(), pos.getY(), pos.getZ(), durationMs);
    }

    public PacketHighlightPatternMaster(int dimensionId, BlockPos pos) {
        this(dimensionId, pos, PatternMasterHighlightClientBridge.DEFAULT_DURATION_MS);
    }

    public int getDimensionId() {
        return dimensionId;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public int getDurationMs() {
        return durationMs;
    }

    public BlockPos getPos() {
        return new BlockPos(x, y, z);
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(dimensionId)
            .writeInt(x)
            .writeInt(y)
            .writeInt(z)
            .writeInt(durationMs);
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        this.dimensionId = buffer.readInt();
        this.x = buffer.readInt();
        this.y = buffer.readInt();
        this.z = buffer.readInt();
        this.durationMs = Math.max(0, buffer.readInt());
    }

    /** Safe to register on both physical sides; delegates to {@link PatternMasterHighlightClientBridge}. */
    public static final class Handler implements IMessageHandler<PacketHighlightPatternMaster, IMessage> {
        @Override
        public IMessage onMessage(PacketHighlightPatternMaster message, MessageContext context) {
            if (message != null) {
                PatternMasterHighlightClientBridge.dispatch(
                    message.dimensionId,
                    message.x,
                    message.y,
                    message.z,
                    message.durationMs
                );
            }
            return null;
        }
    }
}
