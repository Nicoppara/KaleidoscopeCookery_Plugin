package com.dirges.kaleidoscope.cookery.stations;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShelfAndPickleTest {
    @Test void sidedExtraction(){
        assertTrue(ShelfSource.furnace(BlockFace.UP,2,null));
        assertFalse(ShelfSource.furnace(BlockFace.NORTH,2,null));
        assertFalse(ShelfSource.furnace(BlockFace.UP,0,null));
    }
    @Test void wholeGroupsOnly(){
        String salt="kaleidoscope_chinesefood:salt",egg="minecraft:egg",eye="minecraft:spider_eye";
        assertNull(PickleBatch.match(List.of()));
        assertNull(PickleBatch.match(List.of(salt,egg)));
        assertEquals("kaleidoscope_chinesefood:salted_egg",PickleBatch.match(List.of(salt,egg,salt)).id());
        assertEquals("kaleidoscope_chinesefood:century_egg",PickleBatch.match(List.of(egg,"minecraft:charcoal",salt)).id());
        assertEquals(4,PickleBatch.match(List.of(eye,eye,eye,eye)).stacks());
        assertEquals(PickleBatch.match(List.of(salt,egg,salt)), PickleBatch.match(List.of("minecraft:blue_egg",salt,salt)));
        assertEquals(PickleBatch.match(List.of(egg,"minecraft:charcoal",salt)), PickleBatch.match(List.of(salt,"minecraft:brown_egg","minecraft:charcoal")));
        assertNull(PickleBatch.match(List.of(eye,egg)));
    }
}
