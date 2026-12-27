package com.dirges.kaleidoscope.cookery.cooking;

import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MillstoneBatchPlanTest {
    @Test
    void countsEachInputWithoutMultiplyingWorkAndPersistsTheBatch() {
        FoodRecipeRegistry registry = FoodRecipeRegistry.instance();
        Key recipe = Key.of("test:millstone_batch");
        Key input = Key.of("test:batch_wheat");
        Key output = Key.of("test:batch_flour");
        registry.registerAccurate(new AccurateFoodRecipe(recipe, input, List.of(new WeightedResult(output, 1)),
                ApplianceType.MILLSTONE, 2, 3, List.of()));
        try {
            CookingPlan single = registry.planAccurate(ApplianceType.MILLSTONE, input, 1);
            CookingPlan batch = registry.planMillstoneBatch(input, 1, 8);
            assertEquals(single.workRequired(), batch.workRequired());
            assertEquals(2, batch.workRequired());
            assertEquals(8, batch.ingredientCount());
            assertEquals(8, batch.outputs().size());
            assertEquals(24, batch.outputs().stream().mapToInt(CookingPlan.Output::count).sum());
            assertEquals(batch, CookingPlan.load(batch.save()));
        } finally {
            registry.removeAccurate(recipe);
        }
    }
}
