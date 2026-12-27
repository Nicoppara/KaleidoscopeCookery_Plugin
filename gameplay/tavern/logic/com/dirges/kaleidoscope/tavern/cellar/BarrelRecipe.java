package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.recipe.StationRecipe;
import java.util.List;
import java.util.Set;

public record BarrelRecipe(String id, String fluid, List<Set<String>> ingredients, Set<String> carriers, String result, int unitTime) {
    public BarrelRecipe {
        ingredients = StationRecipe.freezeGroups(ingredients, 4, true);
        carriers = Set.copyOf(carriers);
        // Empty resolved tags must retain the recipe's result and block matching/claiming.
        if (id.isBlank() || fluid.isBlank() || result.isBlank()
                || unitTime < 1 || unitTime > Integer.MAX_VALUE / 6) throw new IllegalArgumentException("Invalid barrel recipe: " + id);
    }
    public boolean matches(String inputFluid, List<String> input) { return fluid.equals(inputFluid) && StationRecipe.matches(ingredients, input); }
    public static int yield(List<Integer> amounts) {
        int batch = 16;
        for (int amount : amounts) {
            if (amount == 1) return 1;
            if (amount > 0 && amount < batch) batch = amount;
        }
        return batch;
    }
}
