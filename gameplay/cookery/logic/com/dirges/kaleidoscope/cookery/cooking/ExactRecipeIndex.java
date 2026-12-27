package com.dirges.kaleidoscope.cookery.cooking;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.momirealms.craftengine.core.util.Key;

/** Built with the recipe snapshot. A bucket is only a filter, never proof of a match. */
final class ExactRecipeIndex {
    private record Bucket(ApplianceType appliance, int size, int sum) {
        static Bucket of(ApplianceType appliance, List<Key> ingredients) {
            int sum = 0;
            for (int i = 0; i < ingredients.size(); i++) {
                Key ingredient = ingredients.get(i);
                // Milk tea permits arbitrary mixtures of the six bags. Keep strict recipes
                // in the same bucket so registration order still decides precedence.
                if (!ExactFoodRecipe.TEA_BAGS.contains(ingredient)) sum += ingredient.hashCode();
            }
            return new Bucket(appliance, ingredients.size(), sum);
        }
    }

    private record Ranked(int order, ExactFoodRecipe recipe) {}
    private record Size(ApplianceType type, int count) {}
    private final Map<Bucket, List<Ranked>> fixed = new HashMap<>();
    private final Map<Size, Map<Key, List<Ranked>>> selectors = new HashMap<>();

    ExactRecipeIndex(List<ExactFoodRecipe> recipes) {
        int order = 0;
        for (ExactFoodRecipe recipe : recipes) {
            var entry = new Ranked(order++, recipe);
            if (recipe.choices().isEmpty()) {
                var key = Bucket.of(recipe.cook(), recipe.ingredients());
                fixed.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
            } else {
                // Every successful input must supply one member of this slot. Index only
                // that slot, never the cartesian product of a recipe's alternatives.
                var anchor = recipe.choices().getFirst();
                for (var slot : recipe.choices()) if (slot.size() < anchor.size()) anchor = slot;
                var size = new Size(recipe.cook(), recipe.ingredients().size());
                var byKey = selectors.computeIfAbsent(size, ignored -> new HashMap<>());
                for (Key key : anchor) byKey.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
            }
        }
    }

    ExactFoodRecipe find(ApplianceType appliance, List<Key> ingredients, Key liquid) {
        if (ingredients.isEmpty()) return null;
        Ranked best = null;
        var candidates = fixed.get(Bucket.of(appliance, ingredients));
        if (candidates != null) best = first(candidates, null, appliance, ingredients, liquid);
        var byKey = selectors.isEmpty() ? null : selectors.get(new Size(appliance, ingredients.size()));
        if (byKey != null) {
            for (int i = 0; i < ingredients.size(); i++) {
                Key key = ingredients.get(i);
                var choices = byKey.get(key);
                if (choices == null || ingredients.indexOf(key) != i) continue;
                best = first(choices, best, appliance, ingredients, liquid);
            }
        }
        return best == null ? null : best.recipe;
    }

    private static Ranked first(List<Ranked> candidates, Ranked best, ApplianceType appliance, List<Key> ingredients, Key liquid) {
        for (var entry : candidates) {
            if (best != null && best.order <= entry.order) break;
            if (entry.recipe.matches(appliance, ingredients, liquid)) return entry;
        }
        return best;
    }
}
