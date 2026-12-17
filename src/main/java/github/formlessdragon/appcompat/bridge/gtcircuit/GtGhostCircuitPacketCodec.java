package github.formlessdragon.appcompat.bridge.gtcircuit;

import net.minecraft.network.PacketBuffer;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * Dual-side packet encoding/decoding contract for GregTech #2901 legacy MUI1
 * {@code gregtech.api.gui.widgets.GhostCircuitSlotWidget} client actions (item:149).
 * <p>
 * Mirrors {@code GhostCircuitSlotWidget.handleClientAction(int, PacketBuffer)} verbatim:
 * <ul>
 *     <li>{@code 1} ({@link #ACTION_SET_TO_ZERO}): sets circuit value to {@code 0}</li>
 *     <li>{@code 2} ({@link #ACTION_SET_TO_EMPTY}): clears circuit value to {@code -1}</li>
 *     <li>{@code 3} ({@link #ACTION_SET_TO_N}): reads a VarInt and sets circuit value to {@code n}</li>
 * </ul>
 * Lives outside any mixin package and contains zero client-only references.
 */
public final class GtGhostCircuitPacketCodec {

    public static final int ACTION_SET_TO_ZERO = 1;
    public static final int ACTION_SET_TO_EMPTY = 2;
    public static final int ACTION_SET_TO_N = 3;

    public static final int NO_CONFIG = -1;
    public static final int CIRCUIT_MIN = 0;
    public static final int CIRCUIT_MAX = 32;

    private static final Consumer<PacketBuffer> EMPTY_WRITER = new Consumer<PacketBuffer>() {
        @Override
        public void accept(final PacketBuffer buf) {
            // No payload for SET_TO_ZERO / SET_TO_EMPTY.
        }
    };

    private GtGhostCircuitPacketCodec() {
    }

    public static boolean isValidCircuitValue(final int value) {
        return value == NO_CONFIG || (value >= CIRCUIT_MIN && value <= CIRCUIT_MAX);
    }

    /**
     * Maps a validated circuit value ({@code -1} or {@code 0..32}) to the existing GregTech #2901
     * {@code GhostCircuitSlotWidget} client-action ID.
     */
    public static int actionIdForValue(final int value) {
        if (!isValidCircuitValue(value)) {
            throw new IllegalArgumentException("Circuit value out of range: " + value);
        }
        return value == NO_CONFIG ? ACTION_SET_TO_EMPTY : ACTION_SET_TO_N;
    }

    /**
     * Encodes the packet payload matching {@link #actionIdForValue(int)} into {@code buf}.
     */
    public static void encodePayload(final int value, @Nullable final PacketBuffer buf) {
        if (!isValidCircuitValue(value)) {
            throw new IllegalArgumentException("Circuit value out of range: " + value);
        }
        if (buf == null || value == NO_CONFIG) {
            return;
        }
        buf.writeVarInt(value);
    }

    /**
     * Returns a {@link Consumer} suitable for {@code Widget.writeClientAction(int, Consumer)}.
     */
    public static Consumer<PacketBuffer> writerForValue(final int value) {
        if (!isValidCircuitValue(value)) {
            throw new IllegalArgumentException("Circuit value out of range: " + value);
        }
        if (value == NO_CONFIG) {
            return EMPTY_WRITER;
        }
        return new VarIntPayloadWriter(value);
    }

    /**
     * Decodes a server-bound action ID and buffer identically to GregTech #2901
     * {@code GhostCircuitSlotWidget.handleClientAction(int, PacketBuffer)}.
     *
     * @return the decoded circuit value ({@code -1} or {@code 0..32}), or {@link Integer#MIN_VALUE}
     * if the action ID is unknown or the decoded value is out of range.
     */
    public static int decodeServerAction(final int actionId, @Nullable final PacketBuffer buf) {
        if (actionId == ACTION_SET_TO_ZERO) {
            return 0;
        }
        if (actionId == ACTION_SET_TO_EMPTY) {
            return NO_CONFIG;
        }
        if (actionId == ACTION_SET_TO_N && buf != null && buf.readableBytes() > 0) {
            final int value = buf.readVarInt();
            return isValidCircuitValue(value) ? value : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private static final class VarIntPayloadWriter implements Consumer<PacketBuffer> {
        private final int value;

        private VarIntPayloadWriter(final int value) {
            this.value = value;
        }

        @Override
        public void accept(final PacketBuffer buf) {
            if (buf != null) {
                buf.writeVarInt(this.value);
            }
        }
    }
}
