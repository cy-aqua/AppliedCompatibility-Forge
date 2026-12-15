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

    /**
     * Whether Minecraft's own {@code runTickKeyboard} must still call {@code KeyBinding.onTick} for
     * a press that lwjgl3ify's {@code McKeybindHandler.onKeyEvent} may already have handled.
     * <p>
     * lwjgl3ify skips its key event handling while a screen is open or when the raw event key code is
     * not positive, so vanilla must keep ticking in those cases: allow-user-input screens still rely
     * on the vanilla loop, and virtual character presses queued by {@code Keyboard.addCharEvent} carry
     * raw key zero (vanilla converts them to {@code character + 256}). Only when no screen was open at
     * event entry and the raw event key is positive was the press already ticked by lwjgl3ify; vanilla
     * must then skip its own tick so {@code pressTime} is not incremented twice. The screen state must
     * be sampled at event entry rather than at the {@code onTick} call: a GUI keyboard callback can
     * close a screen before the call, and pressing Esc opens the menu before the call; both must not
     * change the decision that matched lwjgl3ify's listener.
     *
     * @param entryHasScreen whether {@code Minecraft.currentScreen} was non-null when the keyboard
     *        event entered the loop, before GUI keyboard callbacks or the Esc menu handler can change it
     * @param eventKey the raw event key returned by {@code org.lwjgl.input.Keyboard.getEventKey()}
     * @return whether Minecraft's keyboard loop must still call {@code KeyBinding.onTick}
     */
    public static boolean shouldForwardRunTickOnTick(boolean entryHasScreen, int eventKey) {
        return entryHasScreen || eventKey <= 0;
    }
}
