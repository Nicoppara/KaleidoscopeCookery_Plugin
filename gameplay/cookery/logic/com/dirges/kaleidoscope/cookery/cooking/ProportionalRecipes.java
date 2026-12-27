package com.dirges.kaleidoscope.cookery.cooking;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.momirealms.craftengine.core.util.Key;

/** Flexible recipes match one slot per distinct item. Counts only affect quality after matching. */
final class ProportionalRecipes {
    private record Definition(FlexFoodRecipe display, int recipeHash) {}
    private final Map<Key, Definition> definitions = new HashMap<>();
    private final ExactRecipeIndex index;

    ProportionalRecipes(List<ExactFoodRecipe> recipes) {
        index = new ExactRecipeIndex(recipes);
        for (var recipe : recipes) {
            var id = recipe.id();
            String namespace = "kaleidoscopecookery".equals(id.namespace()) ? "kaleidoscope_cookery" : id.namespace();
            definitions.put(id, new Definition(recipe.displayRecipe(), namespace.hashCode() * 31 + id.value().hashCode()));
        }
    }

    FlexFoodRecipe display(Key id) { return definitions.get(id).display(); }

    FlexMatcher.Match match(ApplianceType appliance, List<Key> inputs, Key liquid, long seed) {
        var distinct = new ArrayList<Key>(inputs.size());
        for (var key : inputs) if (!distinct.contains(key)) distinct.add(key);
        var recipe = index.find(appliance, distinct, liquid);
        if (recipe == null) return null;
        var definition = definitions.get(recipe.id());
        int[] counts = new int[recipe.ingredients().size()];
        for (int i=0; i<counts.length; i++) {
            for (var key : inputs) {
                if (recipe.choices().isEmpty() ? recipe.ingredients().get(i).equals(key)
                        : recipe.choices().get(i).contains(key)) counts[i]++;
            }
        }
        var quality = DishQuality.evaluate(seed, definition.recipeHash(), counts, inputs.size());
        return new FlexMatcher.Match(definition.display(), quality, recipe.count() * quality.multiplier());
    }
}
