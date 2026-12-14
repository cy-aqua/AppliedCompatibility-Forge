package github.formlessdragon.appcompat.bridge.gtceu;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** A held-key repeat is skipped only while neither repeat switch is on. */
class KeyGuardPolicyTest {

    @Test
    void pressAlwaysTicksTheBinding() {
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, true));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, true));
    }

    @Test
    void repeatIsSkippedWhenNoRepeatSwitchIsOn() {
        Assertions.assertFalse(KeyGuardPolicy.shouldCallOnTick(true, false, false));
    }

    @Test
    void repeatStillTicksWhenARepeatSwitchIsOn() {
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(true, true, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(true, false, true));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(true, true, true));
    }

    @Test
    void releaseKeepsThePathItAlwaysHad() {
        // A release is never a repeat, so it is never skipped regardless of the repeat switches.
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, false));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, false, true));
        Assertions.assertTrue(KeyGuardPolicy.shouldCallOnTick(false, true, true));
    }
}