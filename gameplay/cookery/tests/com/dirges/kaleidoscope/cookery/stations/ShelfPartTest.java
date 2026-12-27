package com.dirges.kaleidoscope.cookery.stations;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.bukkit.block.BlockFace.*;

class ShelfPartTest {
    @Test void connections() {
        assertEquals(ShelfPart.SINGLE, ShelfPart.select(false,false));
        assertEquals(ShelfPart.LEFT, ShelfPart.select(false,true));
        assertEquals(ShelfPart.RIGHT, ShelfPart.select(true,false));
        assertEquals(ShelfPart.MIDDLE, ShelfPart.select(true,true));
    }

    @Test void modelAxisFollowsFacing() {
        assertEquals(EAST, ShelfPart.right(NORTH));
        assertEquals(SOUTH, ShelfPart.right(EAST));
        assertEquals(WEST, ShelfPart.right(SOUTH));
        assertEquals(NORTH, ShelfPart.right(WEST));
    }
}
