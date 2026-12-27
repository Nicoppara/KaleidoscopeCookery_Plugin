package com.dirges.kaleidoscope.runtime.block;

import net.momirealms.craftengine.core.util.Direction;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlacementFacingTest {
    @Test void cardinalDirectionsFaceThePlacer() {
        assertEquals(Direction.WEST,PlacementFacing.opposite(BlockFace.EAST));
        assertEquals(Direction.EAST,PlacementFacing.opposite(BlockFace.WEST));
        assertEquals(Direction.SOUTH,PlacementFacing.opposite(BlockFace.NORTH));
        assertEquals(Direction.NORTH,PlacementFacing.opposite(BlockFace.SOUTH));
    }
    @Test void unexpectedFacesCannotAbortPlacement() {
        for (var face:BlockFace.values()) assertTrue(PlacementFacing.opposite(face).axis().isHorizontal());
    }
}
