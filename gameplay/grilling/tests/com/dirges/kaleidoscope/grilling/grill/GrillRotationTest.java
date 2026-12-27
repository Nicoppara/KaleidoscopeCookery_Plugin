package com.dirges.kaleidoscope.grilling.grill;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import net.momirealms.craftengine.core.util.Direction;

class GrillRotationTest {
    @Test void returnedRotationDoesNotModifyFollowingFrames() {
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            var frame = GrillDisplayLayout.pose(facing, 1, 2, .25f, .3f, true);
            var expected = new org.joml.Quaternionf(frame.rotation());
            frame.rotation().identity();
            assertEquals(expected, GrillDisplayLayout.pose(facing, 1, 2, .25f, .3f, true).rotation());
        }
    }
}
