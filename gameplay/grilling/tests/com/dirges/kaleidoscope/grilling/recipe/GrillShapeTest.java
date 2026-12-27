package com.dirges.kaleidoscope.grilling.recipe;

import com.dirges.kaleidoscope.grilling.cookery.ApplianceShapes;
import net.momirealms.craftengine.core.util.Direction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GrillShapeTest {
    @Test void everyOrientationMatchesTheBottomTrapdoorCarrier() {
        var pan = new ApplianceShapes.Box(0,0,0,16,3,16);
        for (var facing : new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}) {
            assertEquals(pan,ApplianceShapes.grill(facing));
        }
    }
}
