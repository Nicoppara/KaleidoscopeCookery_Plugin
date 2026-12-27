package com.dirges.kaleidoscope.tavern.cellar;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import org.joml.Quaternionf;
import org.joml.Vector3f;

class CabinetFrameTest {
    @Test void consecutiveDrawsKeepTheirOwnRotationPositionAndLight() {
        var frame = new CabinetDisplayPose.Frame();
        frame.select(new CabinetLayout.Layout(1, 2, 3, (float) Math.PI / 2, .5f));
        var part = new CabinetDisplayPose(new Vector3f(1, 0, 0), new Vector3f(2),
                new Quaternionf(), (byte) 8, 123);
        var first = frame.draw(null, part, 42);
        frame.select(new CabinetLayout.Layout(0, 0, 0, 0, 2));
        var second = frame.draw(null, CabinetDisplayPose.identity(), 42);
        assertTrue(first.translation().equals(new Vector3f(1, 2, 2.5f), .00001f));
        assertEquals(new Vector3f(1), first.appearance().scale());
        assertEquals(123, first.appearance().brightness());
        assertEquals(42, second.appearance().brightness());
        assertEquals(new Vector3f(2), second.appearance().scale());
        assertEquals(new Vector3f(1, 0, 0), part.offset());
    }
}
