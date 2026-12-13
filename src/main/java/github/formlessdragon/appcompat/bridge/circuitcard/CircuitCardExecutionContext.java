package github.formlessdragon.appcompat.bridge.circuitcard;

import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.OptionalInt;

/**
 * Thread-local push/probe execution frame for {@code ae2gtaddon:circuit_card} hardening.
 * <p>
 * Tracks:
 * <ul>
 *     <li>Whether the active {@code PatternProviderLogic} push/probe has a circuit card installed
 *     and is pushing a pattern <em>without</em> any programmed circuit (so the target ghost slot
 *     must be reset to {@code GhostCircuitItemStackHandler.NO_CONFIG (-1)} on real push).</li>
 *     <li>Which external target wrapper instances have already committed their ghost circuit for
 *     the current push (identity-keyed to avoid Java {@code record} value-equality collisions and
 *     avoid adding synthetic instance fields to {@code record} classes).</li>
 *     <li>Pending backup circuit value for synchronous {@code ICraftingMachine.pushPattern} calls.</li>
 * </ul>
 */
public final class CircuitCardExecutionContext {

    public static final class Frame {
        private final Frame previous;
        private final boolean resetToNoCircuit;
        private IdentityHashMap<Object, Boolean> appliedExternalTargets;

        private Frame(@Nullable final Frame previous, final boolean resetToNoCircuit) {
            this.previous = previous;
            this.resetToNoCircuit = resetToNoCircuit;
        }

        public boolean isResetToNoCircuit() {
            return this.resetToNoCircuit;
        }

        public boolean isExternalTargetApplied(final Object wrapperInstance) {
            return this.appliedExternalTargets != null && this.appliedExternalTargets.containsKey(wrapperInstance);
        }

        public void markExternalTargetApplied(final Object wrapperInstance) {
            if (this.appliedExternalTargets == null) {
                this.appliedExternalTargets = new IdentityHashMap<>(4);
            }
            this.appliedExternalTargets.put(wrapperInstance, Boolean.TRUE);
        }
    }

    private static final ThreadLocal<Frame> ACTIVE_FRAME = new ThreadLocal<>();
    private static final ThreadLocal<OptionalInt> PENDING_MACHINE_BACKUP = new ThreadLocal<>();

    private CircuitCardExecutionContext() {
    }

    /**
     * Pushes a frame for a top-level or nested push/probe call.
     *
     * @param topLevel         {@code true} for outermost {@code PatternProviderLogic} entry points
     *                         (clears any stale leaked frame from an earlier uncaught exception)
     * @param resetToNoCircuit {@code true} when the provider has a circuit card and the pattern has
     *                         no programmed circuit input
     * @return the newly pushed frame, which must be passed to {@link #pop(Frame)}
     */
    public static Frame push(final boolean topLevel, final boolean resetToNoCircuit) {
        final Frame prev = topLevel ? null : ACTIVE_FRAME.get();
        final Frame next = new Frame(prev, resetToNoCircuit);
        ACTIVE_FRAME.set(next);
        return next;
    }

    public static void pop(@Nullable final Frame frame) {
        if (frame == null) {
            return;
        }
        if (frame.previous == null) {
            ACTIVE_FRAME.remove();
        } else {
            ACTIVE_FRAME.set(frame.previous);
        }
    }

    @Nullable
    public static Frame currentFrame() {
        return ACTIVE_FRAME.get();
    }

    public static boolean isResetToNoCircuitActive() {
        final Frame frame = ACTIVE_FRAME.get();
        return frame != null && frame.isResetToNoCircuit();
    }

    public static void setPendingMachineBackup(@Nullable final OptionalInt backup) {
        if (backup == null) {
            PENDING_MACHINE_BACKUP.remove();
        } else {
            PENDING_MACHINE_BACKUP.set(backup);
        }
    }

    @Nullable
    public static OptionalInt takePendingMachineBackup() {
        final OptionalInt backup = PENDING_MACHINE_BACKUP.get();
        PENDING_MACHINE_BACKUP.remove();
        return backup;
    }

    public static void clearAllForTesting() {
        ACTIVE_FRAME.remove();
        PENDING_MACHINE_BACKUP.remove();
    }
}
