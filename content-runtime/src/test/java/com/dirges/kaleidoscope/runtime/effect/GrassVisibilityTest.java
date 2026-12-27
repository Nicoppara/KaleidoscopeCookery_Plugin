package com.dirges.kaleidoscope.runtime.effect;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GrassVisibilityTest {
    @Test void inventoryGroupsAreIndependent() {
        for (boolean armor : new boolean[]{false, true}) {
            for (boolean hands : new boolean[]{false, true}) {
                var policy = new TrackedLivingEffect.Visibility(armor, hands);
                assertEquals(armor, policy.visible(false));
                assertEquals(hands, policy.visible(true));
            }
        }
    }

    @Test void restoreKeepsRealInvisibilityAndAllOtherFlags() {
        for (int i = 0; i < 256; i++) {
            assertEquals((byte) (i | 32), TrackedLivingEffect.projectedFlags((byte) i, true));
            assertEquals((byte) i, TrackedLivingEffect.projectedFlags((byte) i, false));
        }
    }
}
