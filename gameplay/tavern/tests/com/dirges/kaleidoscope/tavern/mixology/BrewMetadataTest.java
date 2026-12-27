package com.dirges.kaleidoscope.tavern.mixology;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BrewMetadataTest {
    @Test void handlesUnknownAndOutOfRangeYears() {
        long year = 365L * 24_000;
        var origin = BrewOrigin.fromTags("测试_1", -1);
        assertEquals(1, origin.started(year - 1).year());
        assertEquals(2, origin.started(year).year());
        assertEquals(Integer.MAX_VALUE, origin.started(year * Integer.MAX_VALUE - 1).year());
        assertEquals(0, origin.started(year * Integer.MAX_VALUE).year());
        assertEquals("测试_1", origin.brewer());
        assertEquals("", BrewOrigin.fromTags("bad/name", 9).brewer());
        assertSame(BrewOrigin.UNKNOWN, BrewOrigin.fromTags(null, null));
    }
}
