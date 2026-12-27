package com.dirges.kaleidoscope.grilling.consumption;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GrillingBalanceTest {
    @Test void levelsAndProbabilityBoundaries() {
        var balance=new GrillingBalance(List.of(0d,30d,100d),List.of(6d,10d));
        assertFalse(balance.immune(0,0));
        assertTrue(balance.immune(1,.299));
        assertFalse(balance.immune(1,.30));
        assertTrue(balance.immune(3,.99999));
        assertFalse(balance.immune(3,.2,.2));
        assertTrue(balance.immune(3,.199,.2));
        assertFalse(balance.immune(1,.30,.6));
        assertEquals(0,balance.bonus(-1));
        assertEquals(6,balance.bonus(0));
        assertEquals(10,balance.bonus(3));
    }
}
