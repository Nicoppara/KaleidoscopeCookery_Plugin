package com.dirges.kaleidoscope.cookery.cooking;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DishQualityTest {
    @Test void singleIngredientThresholds() {
        for (long seed = -100; seed <= 100; seed++) {
            assertEquals(DishQuality.POOR, DishQuality.evaluate(seed, 91, new int[]{1}));
            assertEquals(DishQuality.SUPERB, DishQuality.evaluate(seed, 91, new int[]{4}));
        }
    }
    @Test void quantityAndSimilarity() {
        // Random(0) selects weights 2 and 2.
        assertEquals(DishQuality.EXCELLENT, DishQuality.evaluate(0, 0, new int[]{1,1}));
        assertEquals(DishQuality.SUPERB, DishQuality.evaluate(0, 0, new int[]{4,4}));
        assertEquals(DishQuality.POOR, DishQuality.evaluate(0, 0, new int[]{8,1}));
        assertEquals(1, DishQuality.of(0.55).multiplier());
        assertEquals(2, DishQuality.of(0.82).multiplier());
        assertEquals(3, DishQuality.of(0.95).multiplier());
    }
}
