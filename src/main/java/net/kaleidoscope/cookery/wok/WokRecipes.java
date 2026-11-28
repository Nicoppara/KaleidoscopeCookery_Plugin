package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;
import net.momirealms.craftengine.core.util.Key;

import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

record WokRecipes(int delay, int serveTicks, int burnTicks, double damageChance, int animationRadius,
                  Dish burnt, Dish failed, Map<Map<Key, Integer>, Dish> exactRecipes,
                  Map<Integer, List<MenuRecipe>> alternativeRecipes, Map<String, MenuRecipe> catalog, Map<Key, Integer> foods) {
    record Dish(Key item, Key carrier) {}
    record Ingredient(List<Key> accepts, int amount) {}
    record MenuRecipe(String id, List<Ingredient> ingredients, Map<Key, Integer> slots, Dish dish,
                      int stirs, int maxStirs, int portions) {
        int slot(Key item) {
            return slots.getOrDefault(item, -1);
        }

        boolean matches(Map<Key, Integer> counts, int loaded) {
            if (loaded != portions) {
                return false;
            }
            for (int slot = 0; slot < ingredients.size(); slot++) {
                Ingredient ingredient = ingredients.get(slot);
                int count = 0;
                for (int i = 0; i < ingredient.accepts().size(); i++) {
                    count += counts.getOrDefault(ingredient.accepts().get(i), 0);
                }
                if (count != ingredient.amount()) {
                    return false;
                }
            }
            return true;
        }
    }

    static WokRecipes load(SectionNode config, SectionNode foodsConfig, SectionNode recipesConfig) {
        var foodSection = section(foodsConfig, "ingredients");
        Map<Key, Integer> foods = new HashMap<>();
        for (Object rawId : foodSection.value().keySet()) {
            String id = rawId.toString();
            var food = section(foodSection, id);
            foods.put(key(id), integer(food, "stirs", 1, Integer.MAX_VALUE / PotController.MAX_INGREDIENTS));
        }
        var recipes = section(recipesConfig, "recipes");
        Map<Map<Key, Integer>, Dish> byIngredients = new HashMap<>();
        Map<Integer, List<MenuRecipe>> byPortions = new HashMap<>();
        Map<String, MenuRecipe> catalog = new LinkedHashMap<>();
        for (Object rawName : recipes.value().keySet()) {
            String name = rawName.toString();
            SectionNode entry = section(recipes, name);
            List<Ingredient> ingredients = ingredients(entry);
            Map<Key, Integer> slots = new HashMap<>();
            Map<Key, Integer> exact = new HashMap<>();
            int stirs = 0;
            int maxStirs = 0;
            int total = 0;
            for (int slot = 0; slot < ingredients.size(); slot++) {
                Ingredient ingredient = ingredients.get(slot);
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
            var result = entry.getSectionOrNull(Route.from("result"));
            // 第一轮炒锅文件把成品 ID 和容器写在菜谱同一层
            Dish dish = result == null
                    ? new Dish(key(entry.getString(Route.from("result"))), key(entry.getStringOrDefault("minecraft:air", Route.from("carrier"))))
                    : new Dish(key(result.getString(Route.from("item"))), key(result.getStringOrDefault("minecraft:air", Route.from("carrier"))));
            var menu = new MenuRecipe(name, ingredients, Map.copyOf(slots), dish, stirs, maxStirs, total);
            if (exact.size() != ingredients.size()) {
                byPortions.computeIfAbsent(total, ignored -> new ArrayList<>()).add(menu);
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
        List<MenuRecipe> candidates = alternativeRecipes.get(portions);
        if (candidates != null) {
            for (int i = 0; i < candidates.size(); i++) {
                MenuRecipe candidate = candidates.get(i);
                if (candidate.matches(counts, portions)) {
                    return candidate.dish();
                }
            }
        }
        return null;
    }

    private static List<Ingredient> ingredients(SectionNode entry) {
        List<Ingredient> ingredients = new ArrayList<>();
        var fixed = entry.getSectionOrNull(Route.from("ingredients"));
        if (fixed != null) {
            for (Object rawId : fixed.value().keySet()) {
                String id = rawId.toString();
                ingredients.add(new Ingredient(List.of(key(id)), integer(fixed, id, 1, PotController.MAX_INGREDIENTS)));
            }
        } else {
            for (Map<?, ?> row : entry.getMapList(Route.from("ingredients"))) {
                if (!(row.get("amount") instanceof Integer amount) || amount < 1 || amount > PotController.MAX_INGREDIENTS
                        || !(row.get("accepts") instanceof List<?> accepted) || accepted.isEmpty()) {
                    throw new IllegalArgumentException(entry.route() + ".ingredients requires amount and accepts");
                }
                List<Key> keys = new ArrayList<>(accepted.size());
                for (Object value : accepted) {
                    if (!(value instanceof String id)) {
                        throw new IllegalArgumentException(entry.route() + ".ingredients requires item IDs");
                    }
                    keys.add(key(id));
                }
                ingredients.add(new Ingredient(List.copyOf(keys), amount));
            }
        }
        if (ingredients.isEmpty()) {
            throw new IllegalArgumentException(entry.route() + " must use 1–9 portions");
        }
        return List.copyOf(ingredients);
    }

    int effort(Key item) {
        return foods.getOrDefault(item, 0);
    }

    private static SectionNode section(SectionNode parent, String key) {
        var section = parent.getSectionOrNull(Route.from(key));
        if (section == null) {
            throw new IllegalArgumentException("Missing mapping " + parent.route().add(key));
        }
        return section;
    }

    private static int integer(SectionNode config, String key, int minimum, int maximum) {
        if (!(config.getValue(Route.from(key)) instanceof Integer value) || value < minimum || value > maximum) {
            throw new IllegalArgumentException(config.route().add(key) + " must be an integer between " + minimum + " and " + maximum);
        }
        return value;
    }

    private static Key key(String raw) {
        if (raw == null || !raw.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) {
            throw new IllegalArgumentException("Invalid item ID " + raw);
        }
        return Key.of(raw);
    }
}
