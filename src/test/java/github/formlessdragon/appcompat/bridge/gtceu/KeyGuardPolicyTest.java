package github.formlessdragon.appcompat.bridge.gtceu;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Any held-key repeat is skipped, whatever the repeat switches say. */
class KeyGuardPolicyTest {

    @Test
    void pressedTicksTheBinding() {
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, true));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, true));
    }

    @Test
    void repeatedIsSkippedEvenWhenRepeatEventsAreEnabled() {
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true));
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true, true, false));
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true, true, true));
    }

    @Test
    void repeatedIsSkippedEvenWhenAlwaysRepeatKeysIsEnabled() {
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true));
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true, false, true));
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true, true, true));
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true, false, false));
    }

    @Test
    void releasedTicksTheBinding() {
        // A release is not a repeat, so it is never skipped regardless of the repeat switches.
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, true));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, true));
    }

    @Test
    void runTickKeyboardForwardsWhenScreenIsOpen() {
        // lwjgl3ify's listener returns early while a screen is open; allowUserInput screens still
        // depend on Minecraft's own keyboard loop, even for a normal positive key code.
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, 1));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, 67));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, 0));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, -1));
    }

    @Test
    void runTickKeyboardForwardsNonPositiveEventKey() {
        // Keyboard.addCharEvent queues a virtual press with raw event key zero (vanilla turns it
        // into character + 256); lwjgl3ify skips non-positive key codes, so vanilla must tick it.
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(false, 0));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(false, -1));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(false, Integer.MIN_VALUE));
    }

    @Test
    void runTickKeyboardSkipsDuplicateOnTickWhenLwjgl3ifyHandledPress() {
        // No screen open and a real positive key code: lwjgl3ify's listener already called onTick.
        Assertions.assertFalse(KeyGuardPolicy.shouldForwardRunTickOnTick(false, 1));
        Assertions.assertFalse(KeyGuardPolicy.shouldForwardRunTickOnTick(false, 67));
        Assertions.assertFalse(KeyGuardPolicy.shouldForwardRunTickOnTick(false, Integer.MAX_VALUE));
    }

    @Test
    void runTickKeyboardForwardsWhenGuiCallbackClosedScreenAfterEntrySampling() {
        // Entry sample saw a screen, so lwjgl3ify skipped; a GUI keyboard callback at offset 144 closes
        // the screen before onTick at offset 271. The entry sample must keep vanilla ticking the press.
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, 1));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, 67));
        Assertions.assertTrue(KeyGuardPolicy.shouldForwardRunTickOnTick(true, 70));
    }

    @Test
    void runTickKeyboardSkipsWhenEscOpenedMenuAfterEntrySampling() {
        // Entry sample saw no screen, so lwjgl3ify handled the press; pressing Esc opens the menu at
        // offset 190 before onTick at offset 271. The entry sample must still skip vanilla's duplicate.
        Assertions.assertFalse(KeyGuardPolicy.shouldForwardRunTickOnTick(false, 1));
        Assertions.assertFalse(KeyGuardPolicy.shouldForwardRunTickOnTick(false, 67));
        Assertions.assertFalse(KeyGuardPolicy.shouldForwardRunTickOnTick(false, 70));
    }
}
