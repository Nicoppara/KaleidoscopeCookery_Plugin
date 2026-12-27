package com.dirges.kaleidoscope.end.consumption;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.dirges.kaleidoscope.end.consumption.EndEffectRules.assistedVelocity;

class EndEffectRulesTest {
    @Test void takeOffDiveAndRelease() {
        assertEquals(.06, assistedVelocity(0, 1, true, false, false), 1e-8);
        assertEquals(-.085, assistedVelocity(0, -1, true, false, false), 1e-8);
        assertEquals(0, assistedVelocity(0, 1, false, false, false));
        assertTrue(assistedVelocity(0, 0, false, true, false) > 0);
        assertTrue(assistedVelocity(0, 0, false, false, true) < 0);
        assertEquals(.45, assistedVelocity(10, 1, true, true, false));
    }
}
