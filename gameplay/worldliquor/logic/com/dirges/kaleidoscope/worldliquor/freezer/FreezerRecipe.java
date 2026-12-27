package com.dirges.kaleidoscope.worldliquor.freezer;

import com.dirges.kaleidoscope.runtime.recipe.StationRecipe;
import java.util.*;

public record FreezerRecipe(String id, String fluid, int amount, List<Set<String>> ingredients, String result,
                            int count, int ticks, String texture, Set<String> carriers) {
    public FreezerRecipe {
        ingredients = StationRecipe.freezeGroups(ingredients, 4, false); carriers = Set.copyOf(carriers);
        if (amount < 1 || amount > 1000
                || count < 1 || count > 64 || ticks < 1) throw new IllegalArgumentException("Invalid freezer recipe " + id);
    }
    public boolean matches(String storedFluid, int storedAmount, List<String> inputs) {
        return fluid.equals(storedFluid) && storedAmount >= amount && StationRecipe.matches(ingredients, inputs);
    }

    public FreezerState.Batch batch() { return new FreezerState.Batch(id, result, count, ticks, texture, carriers); }
}
