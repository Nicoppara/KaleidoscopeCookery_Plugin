package com.dirges.kaleidoscope.cookery.stations;

import org.junit.jupiter.api.Test;
import org.joml.Vector3f;
import static org.junit.jupiter.api.Assertions.*;

class LanternCurveTest {
    @Test void horizontalCurveHasSymmetricSag(){
        var curve=LanternCurve.of(new Vector3f(),new Vector3f(10,0,0));
        assertEquals(-1.35,curve.points().get(15).y,.001);
        assertEquals(8,curve.lamps().size());
        assertEquals(10,curve.lamps().getFirst().x+curve.lamps().getLast().x,.001);
    }
    @Test void verticalAndShortLinks(){
        var curve=LanternCurve.of(new Vector3f(),new Vector3f(0,5,0));
        assertEquals(4,curve.lamps().size());
        assertEquals(.625,curve.lamps().getFirst().y,.001);
        // The threshold uses arc length. A horizontal link sags, a vertical link does not.
        assertTrue(LanternCurve.of(new Vector3f(),new Vector3f(0,.25f,0)).lamps().isEmpty());
        assertEquals(1,LanternCurve.of(new Vector3f(),new Vector3f(.25f,0,0)).lamps().size());
        assertEquals(.25f,LanternCurve.of(new Vector3f(),new Vector3f(.5f,0,0)).lamps().getFirst().x,.001);
    }
}
