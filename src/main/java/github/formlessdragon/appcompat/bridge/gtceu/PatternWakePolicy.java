package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Decides whether the pattern input hatch has to look at its slots again.
 * <p>
 * The hatch clears its "new items" flag the first time it is read, so a push that failed because the
 * output was full, the controller was off or the machine was still queued leaves material in a slot and
 * the hatch never asks again, which is the stuck-machine report. Keeping the wake-up while any slot
 * still holds material lets the next scan pick that material up as soon as the condition recovers, and
 * the flag stays false when every slot is empty so an idle hatch does not rescan every tick.
 */
public final class PatternWakePolicy {

    private PatternWakePolicy() {
    }

    /**
     * @param newItemsSeen the hatch just read its new-items flag
     * @param anySlotHoldsMaterial whether any pattern slot still holds items or fluids
     * @return whether the hatch should update this tick
     */
    public static boolean shouldWake(boolean newItemsSeen, boolean anySlotHoldsMaterial) {
        return newItemsSeen || anySlotHoldsMaterial;
    }
}