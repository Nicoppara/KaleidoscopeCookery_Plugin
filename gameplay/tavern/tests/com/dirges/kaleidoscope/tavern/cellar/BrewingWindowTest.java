package com.dirges.kaleidoscope.tavern.cellar;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BrewingWindowTest {
    @Test void normalTimingIsIdentityUntilRelease() {
        var rules = BrewingSettings.read(key -> null);
        assertSame(BrewingSettings.DEFAULT, rules);
        for (int tick = -1; tick <= 115; tick++)
            assertEquals(Math.clamp(tick, 0, 111), rules.shaker().hudTick(tick));
    }

    @Test void customizedReleaseUsesArtworkBoundaries() {
        var config = java.util.Map.of("shaker.minimum-ticks", 5, "shaker.recipe-start-ticks", 80,
                "shaker.auto-release-ticks", 150);
        var rules = BrewingSettings.read(config::get);
        assertSame(BrewingSettings.DEFAULT.barrel(), rules.barrel());
        assertEquals(19, rules.shaker().hudTick(5));
        assertEquals(89, rules.shaker().hudTick(80));
        assertEquals(111, rules.shaker().hudTick(150));
        assertThrows(IllegalArgumentException.class, () -> BrewingSettings.read(key -> 1.5));
    }
}
