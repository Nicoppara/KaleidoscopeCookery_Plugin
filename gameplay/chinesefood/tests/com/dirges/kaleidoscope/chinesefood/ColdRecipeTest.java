package com.dirges.kaleidoscope.chinesefood;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ColdRecipeTest {
    @Test void compartmentsCannotProcessEachOthersInputs() {
        assertEquals(36, ColdRecipe.capacity(true));
        assertEquals(54, ColdRecipe.capacity(false));
        for (var recipe : ColdRecipe.values()) {
            assertSame(recipe, ColdRecipe.find(recipe.upper, recipe.input));
            assertNull(ColdRecipe.find(!recipe.upper, recipe.input));
        }
        assertNull(ColdRecipe.find(false,"minecraft:blue_ice"));
        assertNull(ColdRecipe.find(true,"other:mantou"));
    }

    @Test void countAndChainedFreezing() {
        assertEquals(1200, ColdRecipe.SNOW.ticks(1));
        assertEquals(1210, ColdRecipe.TEA.ticks(2));
        assertEquals(1830, ColdRecipe.BUN.ticks(64));
        assertEquals(1800, ColdRecipe.PACK.ticks(1));
        assertEquals(2430, ColdRecipe.BLUE.ticks(64));
        assertThrows(IllegalArgumentException.class, () -> ColdRecipe.PACK.ticks(0));
        assertSame(ColdRecipe.BLUE, ColdRecipe.find(false, ColdRecipe.PACK.output));
    }
}
