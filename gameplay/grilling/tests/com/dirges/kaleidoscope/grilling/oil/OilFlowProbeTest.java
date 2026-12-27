package com.dirges.kaleidoscope.grilling.oil;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OilFlowProbeTest {
    @Test void allowNativeSlopeChecksAcrossTheSameStreamOnly() {
        var oil = new NativeOilRegistry.Pair(new Object(), new Object());
        assertTrue(oil.acceptsFlowProbe(null, oil.flowing()));
        assertTrue(oil.acceptsFlowProbe(null, oil.source()));
        assertFalse(oil.acceptsFlowProbe(null, new Object()));
        assertFalse(oil.acceptsFlowProbe(new Object(), oil.source()));
        assertFalse(oil.acceptsFlowProbe(null, null));
    }
}
