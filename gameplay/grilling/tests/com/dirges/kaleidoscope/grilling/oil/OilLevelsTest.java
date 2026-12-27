package com.dirges.kaleidoscope.grilling.oil;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OilLevelsTest {
    @Test void fillStreamsAndFallsOnly() {
        assertFalse(OilLevels.canFill(0));
        for (int level = 1; level < 16; level++) assertTrue(OilLevels.canFill(level));
        assertFalse(OilLevels.canFill(-1));
        assertFalse(OilLevels.canFill(16));
    }
}
