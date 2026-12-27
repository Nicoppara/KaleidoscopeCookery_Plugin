package com.dirges.kaleidoscope.runtime.recipe;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContentsRepairTest {
    @Test void oilAndSeasoningAreNotEquipment() {
        // Eight oils produce damage 248. The default repair would incorrectly turn eight into 222.
        assertEquals(222, 256 - DurabilityRepair.repairedDamage(256, 248, 25, 150));
        assertTrue(DurabilityRepair.tracksContents("kaleidoscopecookery:oil_pot"));
        assertTrue(DurabilityRepair.tracksContents("kaleidoscope_grilling:oil_pot"));
        assertTrue(DurabilityRepair.tracksContents("kaleidoscope_grilling:special_seasoning"));
        assertFalse(DurabilityRepair.tracksContents("minecraft:diamond_sword"));
        assertFalse(DurabilityRepair.tracksContents("kaleidoscopecookery:iron_kitchen_knife"));
    }
}
