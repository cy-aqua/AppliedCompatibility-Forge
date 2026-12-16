package github.formlessdragon.appcompat.bridge.scalingguis;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pairs ScalingGUIs {@code ClientEventHandler.onPreRenderTooltip} matrix pushes with
 * {@code onPostRenderTooltip} pops.
 * <p>
 * When another mod such as Obscure Tooltips cancels {@code RenderTooltipEvent.Pre} before
 * ScalingGUIs's {@code LOWEST}-priority handler runs and then posts
 * {@code RenderTooltipEvent.PostText} inside its own matrix frame, ScalingGUIs would otherwise pop
 * a matrix it never pushed, causing GL ERROR 1284 (Stack underflow) when the other mod pops.
 * <p>
 * Pure Java with zero Forge, Minecraft, OpenGL, or ScalingGUIs references so it stays completely
 * safe across client/server environments and offline tests.
 */
public final class ScalingGuisTooltipMatrixGuard {

    private static final AtomicInteger PENDING_PUSHES = new AtomicInteger(0);

    private ScalingGuisTooltipMatrixGuard() {
    }

    /**
     * Records a matrix push performed by ScalingGUIs {@code onPreRenderTooltip}.
     *
     * @return the new pending push depth
     */
    public static int recordPush() {
        return PENDING_PUSHES.incrementAndGet();
    }

    /**
     * Consumes one pending ScalingGUIs tooltip matrix push before {@code onPostRenderTooltip}
     * calls {@code GlStateManager.popMatrix()}.
     *
     * @return {@code true} if a matching push was active and consumed, or {@code false} if this
     *         {@code PostText} event is orphaned and {@code popMatrix()} must be skipped
     */
    public static boolean consumePush() {
        while (true) {
            final int current = PENDING_PUSHES.get();
            if (current <= 0) {
                return false;
            }
            if (PENDING_PUSHES.compareAndSet(current, current - 1)) {
                return true;
            }
        }
    }

    /**
     * Clears any unmatched pending tooltip push count across frame/tick boundaries or after an
     * exception aborts tooltip rendering between {@code Pre} and {@code PostText}.
     *
     * @return the number of stale pending pushes that were cleared
     */
    public static int reset() {
        if (PENDING_PUSHES.get() == 0) {
            return 0;
        }
        return PENDING_PUSHES.getAndSet(0);
    }

    /**
     * Returns the current number of unpaired ScalingGUIs tooltip matrix pushes.
     */
    public static int pendingPushDepth() {
        return PENDING_PUSHES.get();
    }
}
