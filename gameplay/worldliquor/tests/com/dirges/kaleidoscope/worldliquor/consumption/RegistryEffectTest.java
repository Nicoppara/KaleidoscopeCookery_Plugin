package com.dirges.kaleidoscope.worldliquor.consumption;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RegistryEffectTest {
    @Test void crazyFollowsTheRegistryAndNeverReappliesItself() {
        assertTrue(WorldLiquorRules.includeInCrazy("minecraft", "new_effect", false));
        assertFalse(WorldLiquorRules.includeInCrazy("example", "haste", false));
        assertTrue(WorldLiquorRules.includeInCrazy("example", "haste", true));
        assertFalse(WorldLiquorRules.includeInCrazy("kaleidoscope_world_liquor", "crazy", true));
    }
}
