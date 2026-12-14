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
}
