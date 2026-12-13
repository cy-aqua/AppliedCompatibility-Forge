package github.formlessdragon.appcompat.bridge.circuitcard;

import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.OptionalInt;

/**
 * Thread-local push/probe execution frame for {@code ae2gtaddon:circuit_card} hardening.
 * <p>
 * Tracks:
 * <ul>
 *     <li>Whether the active {@code PatternProviderLogic} push/probe has {@code ae2gtaddon:circuit_card}
 *     installed and what ghost circuit configuration should be applied on real push:
 *     {@code >= 0} for a pattern containing a programmed circuit ({@code 0..32}), or
 *     {@link CircuitCardRuntimeGuard#NO_CIRCUIT_SENTINEL} ({@code -1}) for a pattern without any
 *     programmed circuit.</li>
 *     <li>Which external target wrapper instances have already committed their ghost circuit for
 *     the current push (identity-keyed to avoid Java {@code record} value-equality collisions and
 *     avoid adding synthetic instance fields to {@code record} classes).</li>
 *     <li>Pending backup circuit value for synchronous {@code ICraftingMachine.pushPattern} calls.</li>
 * </ul>
 */
public final class CircuitCardExecutionContext {

    public static final class Frame {
        private final Frame previous;
        private final boolean circuitControlActive;
        private final int desiredCircuitConfig;
        private final boolean fromP2p;
        private IdentityHashMap<Object, Boolean> appliedExternalTargets;

        private Frame(@Nullable final Frame previous,
                      final boolean circuitControlActive,
                      final int desiredCircuitConfig,
                      final boolean fromP2p) {
            this.previous = previous;
            this.circuitControlActive = circuitControlActive;
            this.desiredCircuitConfig = desiredCircuitConfig;
            this.fromP2p = fromP2p;
        }

        public boolean isCircuitControlActive() {
            return this.circuitControlActive;
        }

        public int getDesiredCircuitConfig() {
            return this.desiredCircuitConfig;
        }

        public boolean isFromP2p() {
            return this.fromP2p;
        }

        public boolean isResetToNoCircuit() {
            return this.circuitControlActive
                && this.desiredCircuitConfig == CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL;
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
     * Legacy overload preserving compatibility with existing unit tests: activates no-circuit reset
     * when {@code resetToNoCircuit} is {@code true}, otherwise disables circuit control for this frame.
     */
    public static Frame push(final boolean topLevel, final boolean resetToNoCircuit) {
        return push(topLevel, resetToNoCircuit, CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL);
    }

    /**
     * Pushes a frame for a top-level or nested push/probe call.
     *
     * @param topLevel             {@code true} for outermost {@code PatternProviderLogic} entry points
     *                             (clears any stale leaked frame from an earlier uncaught exception)
     * @param circuitControlActive {@code true} when the provider has {@code ae2gtaddon:circuit_card}
     * @param desiredCircuitConfig target ghost circuit ({@code 0..32} or
     *                             {@link CircuitCardRuntimeGuard#NO_CIRCUIT_SENTINEL} {@code -1})
     * @return the newly pushed frame, which must be passed to {@link #pop(Frame)}
     */
    public static Frame push(final boolean topLevel,
                             final boolean circuitControlActive,
                             final int desiredCircuitConfig) {
        return push(topLevel, circuitControlActive, desiredCircuitConfig, false);
    }

    /**
     * Pushes a frame for a top-level or nested push/probe call, recording whether it originated
     * from a Pattern Provider P2P tunnel path.
     */
    public static Frame push(final boolean topLevel,
                             final boolean circuitControlActive,
                             final int desiredCircuitConfig,
                             final boolean fromP2p) {
        final Frame prev = topLevel ? null : ACTIVE_FRAME.get();
        final Frame next = new Frame(prev, circuitControlActive, desiredCircuitConfig, fromP2p);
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

    public static boolean isCircuitControlActive() {
        final Frame frame = ACTIVE_FRAME.get();
        return frame != null && frame.isCircuitControlActive();
    }

    public static int getDesiredCircuitConfig() {
        final Frame frame = ACTIVE_FRAME.get();
        return frame != null && frame.isCircuitControlActive()
            ? frame.getDesiredCircuitConfig()
            : CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL;
    }

    public static boolean isResetToNoCircuitActive() {
        final Frame frame = ACTIVE_FRAME.get();
        return frame != null && frame.isResetToNoCircuit();
    }

    public static boolean isFromP2pActive() {
        final Frame frame = ACTIVE_FRAME.get();
        return frame != null && frame.isFromP2p();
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
