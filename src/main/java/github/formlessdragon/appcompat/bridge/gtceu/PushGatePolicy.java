package github.formlessdragon.appcompat.bridge.gtceu;

/** Whether a new order may be pushed into a pattern input hatch. */
public final class PushGatePolicy {

    private PushGatePolicy() {
    }

    /**
     * @param controllers number of controllers the hatch and its mirrors are attached to
     * @param readyControllers how many of those are formed and running
     * @return whether the push may go ahead
     */
    public static boolean allowsPush(int controllers, int readyControllers) {
        if (controllers <= 0) {
            // Nothing is attached yet (for example while the multiblock is being built); do not block,
            // the part has nothing to push into anyway and refusing here would look like a lost order.
            return true;
        }
        return readyControllers > 0;
    }
}