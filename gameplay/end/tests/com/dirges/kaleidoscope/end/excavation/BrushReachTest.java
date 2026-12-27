package com.dirges.kaleidoscope.end.excavation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.Location;

class BrushReachTest {
    @Test void checksEightBlocksFromCentreWithoutMovingTheBlock() {
        Location block = new Location(null, -17, 64, 0);
        Location eye = new Location(null, -8.5, 64.5, .5);
        assertTrue(BrushableBlockController.withinReach(eye, block));
        assertFalse(BrushableBlockController.withinReach(eye.add(.001, 0, 0), block));
        assertEquals(-17, block.getX());
    }
}
