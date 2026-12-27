package com.dirges.kaleidoscope.runtime.recipe;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LargeDurabilityTest {
    @Test void percentageDoesNotOverflow() {
        assertEquals(0, DurabilityRepair.repairedDamage(Integer.MAX_VALUE, Integer.MAX_VALUE, 100, 1));
        assertEquals(1_073_741_823, DurabilityRepair.repairedDamage(Integer.MAX_VALUE, Integer.MAX_VALUE, 50, 1));
        assertEquals(7, DurabilityRepair.repairedDamage(11, 10, 20, 1));
        assertThrows(IllegalArgumentException.class, () -> DurabilityRepair.repairedDamage(10, 0, 0, 1));
    }
}
