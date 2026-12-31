package com.dirges.kaleidoscope.tavern.interior;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IncenseSpriteTest {
    @Test void butterflyCyclesEveryFiveTicks() {
        var sprite = IncenseSprite.from("butterfly_incense");
        for (int tick = 0; tick < 30; tick++) assertEquals(15 + tick / 5 % 3, sprite.frame(1, tick));
    }

    @Test void glowPulsesAndPlumesFade() {
        assertTrue(IncenseSprite.FIREFLY.opacity(10, 60, true) < IncenseSprite.FIREFLY.opacity(0, 60, true));
        for (var style : IncenseSprite.values()) {
            assertEquals(255, style.opacity(0, 25, false));
            assertTrue(style.opacity(20, 25, false) < 255);
            assertEquals(0, style.opacity(25, 25, false));
        }
    }
}
