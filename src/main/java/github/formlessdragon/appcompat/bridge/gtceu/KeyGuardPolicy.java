package github.formlessdragon.appcompat.bridge.gtceu;

/** Whether lwjgl3ify should run the key binding tick for an incoming key event. */
public final class KeyGuardPolicy {

    private KeyGuardPolicy() {
    }

    /**
     * @param repeated whether the event is a held-key repeat
     * @param repeatEventsEnabled whether raw repeat events are enabled in the input layer
     * @param alwaysRepeatKeys whether lwjgl3ify is configured to always repeat keys
     * @return whether the binding tick should still run
     */
    public static boolean shouldCallOnTick(boolean repeated, boolean repeatEventsEnabled, boolean alwaysRepeatKeys) {
        if (!repeated) {
            // A press (or anything that is not a repeat) always ticks as before.
            return true;
        }
        return repeatEventsEnabled || alwaysRepeatKeys;
    }
}