package com.dirges.kaleidoscope.chinesefood;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class LanternMotionTest {
    private static LanternMotion spawn(double y, double vx, double vy, double vz) {
        return new LanternMotion(new UUID(23, 51), 0, y, 0, vx, vy, vz);
    }

    @Test void acceleratesBeforeDampingAndExpiresAtFourHundred() {
        var motion = spawn(64,0,0,0);
        assertTrue(motion.advance(319));
        assertEquals(64.008, motion.y, 1e-9);
        assertTrue(motion.advance(319));
        assertEquals(64.008 + .008 * .98 + .008, motion.y, 1e-9);
        for (int i = 3; i < 400; i++) assertTrue(motion.advance(319));
        assertFalse(motion.advance(319));
        assertEquals(400, motion.age);
        assertTrue(motion.y > 100 && motion.y < 135);
        assertTrue(motion.riseSpeed >= .1 && motion.riseSpeed < .17);
        assertTrue(Float.isFinite(motion.yaw));
        assertNotEquals(0, motion.yaw);
    }

    @Test void dispenserMovesHorizontallyAndWorldCeilingDiscards() {
        var launch = spawn(100, -.3, .1, 0);
        assertTrue(launch.advance(319));
        assertEquals(-.3, launch.x, 1e-9);
        assertEquals(100.108, launch.y, 1e-9);
        assertEquals(0, launch.z, 1e-9);
        assertFalse(spawn(339,0,0,0).advance(319));
    }
}
