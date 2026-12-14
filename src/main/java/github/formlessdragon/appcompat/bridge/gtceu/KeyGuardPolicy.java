package github.formlessdragon.appcompat.bridge.gtceu;

/** Whether lwjgl3ify should run the key binding tick for an incoming key event. */
public final class KeyGuardPolicy {

    private KeyGuardPolicy() {
    }

    /**
     * @param repeated whether the event is a held-key repeat
     * @return whether the binding tick should still run; any repeat is skipped, everything else ticks
     */
    public static boolean shouldCallOnTick(boolean repeated) {
        return !repeated;
    }

    /**
     * Legacy overload that also receives the input-layer repeat switches. Those switches are ignored:
     * a repeat is always skipped even when repeat events or always-repeat keys are enabled.
     *
     * @param repeated whether the event is a held-key repeat
     * @param repeatEventsEnabled ignored
     * @param alwaysRepeatKeys ignored
     * @return whether the binding tick should still run
     */
    public static boolean shouldCallOnTick(boolean repeated, boolean repeatEventsEnabled, boolean alwaysRepeatKeys) {
        return shouldCallOnTick(repeated);
    }
}
