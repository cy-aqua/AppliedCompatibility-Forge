package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Pure side-neutral state tracker for the 9-second through-wall pattern master highlight box.
 * <p>
 * Supports activation/refresh, expiry checks, automatic clearing on dimension mismatch, and
 * explicit clearing on world unload or disconnect.
 */
public final class PatternMasterHighlightState {

    private boolean active;
    private int dimensionId;
    private int x;
    private int y;
    private int z;
    private long expiresAtMs;

    /** Activates or refreshes the highlight timer at {@code (dimensionId, x, y, z)}. */
    public synchronized void activate(int dimensionId, int x, int y, int z, int durationMs, long nowMs) {
        if (durationMs <= 0) {
            clear();
            return;
        }
        this.active = true;
        this.dimensionId = dimensionId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.expiresAtMs = nowMs + (long) durationMs;
    }

    /**
     * Checks whether the highlight is still active in {@code currentDimensionId} at {@code nowMs}.
     * Automatically clears expired or wrong-dimension highlights.
     */
    public synchronized boolean isActiveForDimension(int currentDimensionId, long nowMs) {
        if (!active) {
            return false;
        }
        if (nowMs >= expiresAtMs || currentDimensionId != dimensionId) {
            clear();
            return false;
        }
        return true;
    }

    /** Clears the active highlight immediately (e.g. on dimension switch or disconnect). */
    public synchronized void clear() {
        this.active = false;
        this.expiresAtMs = 0L;
    }

    public synchronized boolean isActive() {
        return active;
    }

    public synchronized int dimensionId() {
        return dimensionId;
    }

    public synchronized int x() {
        return x;
    }

    public synchronized int y() {
        return y;
    }

    public synchronized int z() {
        return z;
    }

    public synchronized long expiresAtMs() {
        return expiresAtMs;
    }

    public synchronized long remainingMs(long nowMs) {
        if (!active || nowMs >= expiresAtMs) {
            return 0L;
        }
        return expiresAtMs - nowMs;
    }
}
