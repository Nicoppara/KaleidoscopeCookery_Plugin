package com.dirges.kaleidoscope.cookery.cooking;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FlexRecipeIndexTest {
    private static Key k(String value) { return Key.of("test:" + value); }

    @Test
    void mixedMasksNeverChangeSingleIngredientOrTieResults() {
        Key cod = k("cod"), salmon = k("salmon"), fish = k("fish"), rice = k("rice");
        var groups = new FoodGroupView(Map.of(cod, fish, salmon, fish), Set.of(k("salt")));
        var recipes = List.of(
                FlexFoodRecipe.of(k("first"), k("one"), ApplianceType.POT, Map.of(cod, 1), List.of(), null, false, false),
                FlexFoodRecipe.of(k("second"), k("two"), ApplianceType.POT, Map.of(salmon, 1), List.of(), null),
                FlexFoodRecipe.of(k("rice"), k("three"), ApplianceType.POT, Map.of(rice, 1), List.of(), null));
        var index = new FlexRecipeIndex(recipes, groups);
        for (int i = 0; i < 8; i++) {
            assertSame(recipes.getFirst(), index.match(ApplianceType.POT, List.of(cod, rice), null, 0, i).recipe());
            assertSame(recipes.get(1), index.match(ApplianceType.POT, List.of(salmon), null, 0, i).recipe());
            assertSame(recipes.get(1), index.match(ApplianceType.POT, List.of(fish, k("salt")), null, 0, i).recipe());
            assertSame(recipes.get(2), index.match(ApplianceType.POT, List.of(rice), null, 0, i).recipe());
            assertNull(index.match(ApplianceType.STOCKPOT, List.of(cod), null, 0, i));
        }
    }

    @Test
    void randomizedSelectionPreservesFullScanResultsIncludingQualityAndPortionCount() {
        var keys = List.of(k("egg"), k("blue_egg"), k("yolk"), k("fish"), k("cod"), k("salt"), k("rice"),
                k("bean"), k("spice"), k("sugar"), k("mushroom"), k("kelp"), k("unknown"));
        var groups = new FoodGroupView(Map.of(k("egg"), k("yolk"), k("blue_egg"), k("yolk"),
                k("cod"), k("fish")), Set.of(k("salt"), k("sugar"), k("spice")));
        var random = new Random(37);
        var recipes = new ArrayList<FlexFoodRecipe>();
        for (int n = 0; n < 90; n++) {
            var weights = new LinkedHashMap<Key, Integer>();
            int size = 1 + random.nextInt(4);
            for (int i = 0; i < size; i++) weights.merge(keys.get(random.nextInt(12)), 1, Integer::sum);
            recipes.add(FlexFoodRecipe.of(k("recipe" + n), k("meal" + n),
                    n % 3 == 0 ? ApplianceType.STOCKPOT : ApplianceType.POT, weights,
                    n % 4 == 0 ? List.of(k("water")) : List.of(), null,
                    random.nextBoolean(), random.nextBoolean(), 0, 0, random.nextBoolean()));
        }
        var index = new FlexRecipeIndex(recipes, groups);
        int matches = 0;
        for (int n = 0; n < 2400; n++) {
            var inputs = new ArrayList<Key>();
            int size = random.nextInt(10);
            for (int i = 0; i < size; i++) inputs.add(keys.get(random.nextInt(keys.size())));
            var type = random.nextBoolean() ? ApplianceType.POT : ApplianceType.STOCKPOT;
            Key liquid = random.nextBoolean() ? k("water") : null;
            double threshold = random.nextBoolean() ? 0 : 0.8;
            long seed = random.nextLong();
            var expected = FlexMatcher.bestMatch(recipes, threshold, type, inputs, liquid, groups, Map.of(), seed);
            var actual = index.match(type, inputs, liquid, threshold, seed);
            assertEquals(expected, actual, () -> type + " " + inputs);
            if (expected != null) matches++;
        }
        assertTrue(matches > 100 && matches < 2300);
    }
}
