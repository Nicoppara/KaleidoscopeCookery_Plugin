package com.dirges.kaleidoscope.runtime.effect;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InstantSmeltingTest {
    @Test void aSuccessfulDropListUsesOneChargeRegardlessOfSize() {
        assertEquals(0, InstantSmelting.limit(-1));
        assertEquals(16, InstantSmelting.limit(0));
        assertEquals(32, InstantSmelting.limit(1));
        assertEquals(15, InstantSmelting.debit(16, 3, true));
        assertEquals(16, InstantSmelting.debit(16, 0, true));
        assertEquals(0, InstantSmelting.debit(1, 64, true));
        assertEquals(0, InstantSmelting.debit(0, 1, true));
        assertEquals(1, InstantSmelting.debit(3, 2, false));
    }
    @Test void oreFilterCoversNetherAndDeepOres() {
        assertTrue(InstantSmelting.ore(Material.DEEPSLATE_IRON_ORE));
        assertTrue(InstantSmelting.ore(Material.ANCIENT_DEBRIS));
        assertFalse(InstantSmelting.ore(Material.SAND));
    }
}
