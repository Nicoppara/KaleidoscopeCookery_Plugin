package com.dirges.kaleidoscope.worldliquor.brewing;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BrewAcceleratorTest {
    @Test void independentDeadlinesUseWorldTicksAndExpireExactlyOnce() {
        long start = 12_345, first = start + BrewAccelerator.COOLDOWN_TICKS;
        assertEquals(2400, BrewAccelerator.remaining(start, first));
        assertEquals(0, BrewAccelerator.remaining(start, 0));
        long second = first + 100;
        assertEquals(1, BrewAccelerator.remaining(first - 1, first));
        assertEquals(0, BrewAccelerator.remaining(first, first));
        assertEquals(100, BrewAccelerator.remaining(first, second));
        assertEquals(0, BrewAccelerator.remaining(second + 1, second));
    }
}
