package com.dirges.kaleidoscope.cookery.cooking;

import java.util.BitSet;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.momirealms.craftengine.core.util.Key;

/** One required input per recipe is sufficient to shortlist it. Scoring still checks all inputs. */
final class FlexRecipeIndex {
    private final List<FlexFoodRecipe> recipes;
    private final FoodGroupView groups;
    private final Map<FlexFoodRecipe, FlexMatcher.Ideal> compiled = new IdentityHashMap<>();
    private final Map<ApplianceType, Map<Key, BitSet>> byInput = new EnumMap<>(ApplianceType.class);

    FlexRecipeIndex(List<FlexFoodRecipe> recipes, FoodGroupView groups) {
        this.recipes = List.copyOf(recipes);
        this.groups = groups;
        var canonical = new EnumMap<ApplianceType, Map<Key, BitSet>>(ApplianceType.class);
        for (int i = 0; i < recipes.size(); i++) {
            FlexFoodRecipe recipe = recipes.get(i);
            var ideal = FlexMatcher.compile(recipe, groups);
            compiled.put(recipe, ideal);
            Key anchor = ideal.weights().keySet().stream().min(Comparator.comparing(Key::asString)).orElse(null);
            if (anchor == null) continue;
            var table = recipe.useEquivalentFoods() && groups.hasEquivalents() ? canonical : byInput;
            table.computeIfAbsent(recipe.cook(), ignored -> new HashMap<>())
                    .computeIfAbsent(anchor, ignored -> new BitSet()).set(i);
        }
        // Expand the frozen equivalence table once. Keys not in the table are their own canonical IDs.
        canonical.forEach((type, masks) -> {
            Map<Key, BitSet> inputs = byInput.computeIfAbsent(type, ignored -> new HashMap<>());
            masks.forEach((key, mask) -> {
                if (!groups.equivalents().containsKey(key)) merge(inputs, key, mask);
            });
            groups.equivalents().forEach((item, key) -> {
                BitSet mask = masks.get(key);
                if (mask != null) merge(inputs, item, mask);
            });
        });
    }

    private static void merge(Map<Key, BitSet> inputs, Key item, BitSet equivalent) {
        // Only a directly registered mask can already be present. Never mutate a shared group mask.
        BitSet direct = inputs.putIfAbsent(item, equivalent);
        if (direct != null) direct.or(equivalent);
    }

    FlexMatcher.Match match(ApplianceType type, List<Key> ingredients, Key liquid, double minScore, long seed) {
        Map<Key, BitSet> inputs = byInput.get(type);
        if (inputs == null) return null;
        BitSet candidates = null;
        boolean shared = true;
        for (Key ingredient : ingredients) {
            BitSet mask = inputs.get(ingredient);
            if (mask == null || mask == candidates) continue;
            if (candidates == null) {
                candidates = mask;
            } else {
                if (shared) {
                    var union = new BitSet();
                    union.or(candidates);
                    candidates = union;
                    shared = false;
                }
                candidates.or(mask);
            }
        }
        if (candidates == null) return null;
        return FlexMatcher.bestMatch(recipes, minScore, type, ingredients, liquid, groups, compiled, seed, candidates);
    }
}
