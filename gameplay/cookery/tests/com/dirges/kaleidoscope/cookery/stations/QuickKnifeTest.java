package com.dirges.kaleidoscope.cookery.stations;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class QuickKnifeTest {
    @Test void stagesStartAtOneAndSaturate() {
        assertEquals(2, QuickKnife.advance(1, 5, -1));
        assertEquals(2, QuickKnife.advance(1, 5, 0));
        assertEquals(3, QuickKnife.advance(1, 5, 1));
        assertEquals(5, QuickKnife.advance(1, 5, 2));
        assertEquals(4, QuickKnife.advance(1, 4, 2));
        assertEquals(5, QuickKnife.advance(1, 10, Integer.MAX_VALUE));
        assertEquals(5, QuickKnife.advance(4, 5, 1));
    }
}
