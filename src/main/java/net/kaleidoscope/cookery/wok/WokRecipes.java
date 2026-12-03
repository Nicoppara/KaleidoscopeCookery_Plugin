package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.recipe.CookingRecipe.Dish;
import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.kaleidoscope.cookery.config.CookeryYaml.integer;
import static net.kaleidoscope.cookery.config.CookeryYaml.key;
import static net.kaleidoscope.cookery.config.CookeryYaml.section;
import static net.kaleidoscope.cookery.recipe.CookingRecipe.ingredients;

public record WokRecipes(int delay, int serveTicks, int burnTicks, double damageChance, int animationRadius,
                  Dish burnt, Dish failed, Map<Map<Key, Integer>, Dish> exactRecipes,
                  Map<Integer, List<CookingRecipe>> alternativeRecipes, Map<String, CookingRecipe> catalog, Map<Key, Integer> foods) {
    public static WokRecipes load(SectionNode config, SectionNode foodsConfig, SectionNode recipesConfig) {
        var foodSection = section(foodsConfig, "ingredients");
        Map<Key, Integer> foods = new HashMap<>();
        for (Object rawId : foodSection.value().keySet()) {
            String id = rawId.toString();
            var food = section(foodSection, id);
            foods.put(key(id), integer(food, "stirs", 1, Integer.MAX_VALUE / PotController.MAX_INGREDIENTS));
        }
        var recipes = section(recipesConfig, "recipes");
        Map<Map<Key, Integer>, Dish> byIngredients = new HashMap<>();
        Map<Integer, List<CookingRecipe>> byPortions = new HashMap<>();
        Map<String, CookingRecipe> catalog = new LinkedHashMap<>();
        for (Object rawName : recipes.value().keySet()) {
            String name = rawName.toString();
            SectionNode entry = section(recipes, name);
            var ingredients = ingredients(entry);
            Map<Key, Integer> slots = new HashMap<>();
            Map<Key, Integer> exact = new HashMap<>();
            int stirs = 0;
            int maxStirs = 0;
            int total = 0;
            for (int slot = 0; slot < ingredients.size(); slot++) {
                var ingredient = ingredients.get(slot);
                int min = Integer.MAX_VALUE;
                int max = 0;
                for (Key item : ingredient.accepts()) {
                    Integer effort = foods.get(item);
                    if (effort == null) {
                        throw new IllegalArgumentException(entry.route() + " uses an unregistered ingredient " + item);
                    }
                    if (slots.putIfAbsent(item, slot) != null) {
                        throw new IllegalArgumentException(entry.route() + " repeats ingredient " + item);
                    }
                    min = Math.min(min, effort);
                    max = Math.max(max, effort);
                }
                total += ingredient.amount();
                if (total > PotController.MAX_INGREDIENTS) {
                    throw new IllegalArgumentException(entry.route() + " must use 1–9 portions");
                }
                stirs += min * ingredient.amount();
                maxStirs += max * ingredient.amount();
                if (ingredient.accepts().size() == 1) {
                    exact.put(ingredient.accepts().getFirst(), ingredient.amount());
                }
            }
            Dish dish = CookingRecipe.result(entry);
            var menu = new CookingRecipe(name, ingredients, Map.copyOf(slots), dish, stirs, maxStirs, total, null, 0);
            if (exact.size() != ingredients.size()) {
                var candidates = byPortions.computeIfAbsent(total, ignored -> new ArrayList<>());
                CookingRecipe.checkOverlap(menu, candidates, entry);
                candidates.add(menu);
            } else if (byIngredients.putIfAbsent(Map.copyOf(exact), dish) != null) {
                throw new IllegalArgumentException(entry.route() + " repeats an ingredient combination");
            }
            catalog.put(name, menu);
        }
        var pot = section(config, "pot");
        Object chanceValue = pot.getValue(Route.from("shovel-damage-chance"));
        double chance = chanceValue instanceof Number number ? number.doubleValue() : -1;
        if (!(chance >= 0 && chance <= 1)) {
            throw new IllegalArgumentException("pot.shovel-damage-chance must be between 0 and 1");
        }
        byPortions.replaceAll((portions, candidates) -> List.copyOf(candidates));
        return new WokRecipes(integer(pot, "interaction-delay", 1, Integer.MAX_VALUE),
                integer(pot, "serve-ticks", 1, Integer.MAX_VALUE),
                integer(pot, "burn-ticks", 1, Integer.MAX_VALUE),
                chance, integer(pot, "animation-chunk-radius", 0, 32),
                new Dish(key(pot.getString(Route.from("burnt-result"))), key(pot.getString(Route.from("burnt-carrier")))),
                new Dish(key(pot.getStringOrDefault("kaleidoscopecookery:suspicious_stir_fry", Route.from("failed-result"))),
                        key(pot.getStringOrDefault("minecraft:bowl", Route.from("failed-carrier")))),
                Map.copyOf(byIngredients), Map.copyOf(byPortions), Collections.unmodifiableMap(catalog), Map.copyOf(foods));
    }

    Dish match(Map<Key, Integer> counts, int portions) {
        Dish exact = exactRecipes.get(counts);
        if (exact != null) {
            return exact;
        }
        List<CookingRecipe> candidates = alternativeRecipes.get(portions);
        if (candidates != null) {
            for (int i = 0; i < candidates.size(); i++) {
                CookingRecipe candidate = candidates.get(i);
                if (candidate.matches(counts, portions)) {
                    return candidate.dish();
                }
            }
        }
        return null;
    }

    int effort(Key item) {
        return foods.getOrDefault(item, 0);
    }

}
