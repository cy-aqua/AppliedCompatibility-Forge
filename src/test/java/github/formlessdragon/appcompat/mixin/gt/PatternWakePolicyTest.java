package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.PatternWakePolicy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** The hatch has to wake when material is still waiting, and stay quiet when nothing is. */
class PatternWakePolicyTest {

    @Test
    void wakesWhenNewItemsArrived() {
        Assertions.assertTrue(PatternWakePolicy.shouldWake(true, false));
        Assertions.assertTrue(PatternWakePolicy.shouldWake(true, true));
    }

    @Test
    void wakesWhenASlotStillHoldsMaterial() {
        Assertions.assertTrue(PatternWakePolicy.shouldWake(false, true),
            "a stuck push leaves material behind and must trigger another scan");
    }

    @Test
    void staysIdleWhenNothingIsWaiting() {
        Assertions.assertFalse(PatternWakePolicy.shouldWake(false, false),
            "an idle hatch must not rescan every tick");
    }
}
