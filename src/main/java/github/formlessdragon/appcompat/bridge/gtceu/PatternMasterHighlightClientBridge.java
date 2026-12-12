package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Side-safe callback bridge for {@link appeng.core.sync.packets.PacketHighlightPatternMaster}.
 * <p>
 * Keeps {@code PacketHighlightPatternMaster.Handler} free of any client-only class references so
 * dedicated servers can safely register and encode discriminator 3. Client initialization registers
 * a {@link Listener} (e.g. from {@code ClientProxy} in Phase 3) to render the 9-second through-wall
 * highlight box and print the master coordinates in chat.
 */
public final class PatternMasterHighlightClientBridge {

    /** Default highlight duration: 9 seconds (9000 ms). */
    public static final int DEFAULT_DURATION_MS = 9_000;

    @FunctionalInterface
    public interface Listener {
        void onHighlightPatternMaster(int dimensionId, int x, int y, int z, int durationMs);
    }

    private static volatile Listener listener;

    private PatternMasterHighlightClientBridge() {
    }

    public static void setListener(Listener newListener) {
        listener = newListener;
    }

    public static Listener getListener() {
        return listener;
    }

    public static void clearListener() {
        listener = null;
    }

    /**
     * Dispatches a highlight payload to the registered client listener, if any.
     *
     * @return {@code true} if a listener handled the event, {@code false} when no listener is registered
     */
    public static boolean dispatch(int dimensionId, int x, int y, int z, int durationMs) {
        Listener active = listener;
        if (active == null) {
            return false;
        }
        active.onHighlightPatternMaster(dimensionId, x, y, z, durationMs);
        return true;
    }
}
