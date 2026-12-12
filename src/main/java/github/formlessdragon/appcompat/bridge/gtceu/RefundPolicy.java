package github.formlessdragon.appcompat.bridge.gtceu;

/** Whether a right click should refund the material a pattern slot still holds. */
public final class RefundPolicy {

    private RefundPolicy() {
    }

    /**
     * @param sneaking the player is sneaking
     * @param emptyHand the held hand is empty, so no tool or block action is meant
     * @param anySlotHoldsMaterial a pattern slot still holds items or fluids
     * @return whether the click should refund instead of opening the interface
     */
    public static boolean shouldRefund(boolean sneaking, boolean emptyHand, boolean anySlotHoldsMaterial) {
        return sneaking && emptyHand && anySlotHoldsMaterial;
    }
}