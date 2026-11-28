package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.core.util.Key;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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

    static WokRecipes load(ConfigurationSection config, File foodsFile, File recipesFile) {
        var foodSection = section(loadYaml(foodsFile), "ingredients");
        Map<Key, Integer> foods = new HashMap<>();
        for (String id : foodSection.getKeys(false)) {
            var food = section(foodSection, id);
            foods.put(key(id), integer(food, "stirs", 1, Integer.MAX_VALUE / PotController.MAX_INGREDIENTS));
        }
        var recipes = section(loadYaml(recipesFile), "recipes");
        Map<Map<Key, Integer>, Dish> byIngredients = new HashMap<>();
        Map<Integer, List<MenuRecipe>> byPortions = new HashMap<>();
        Map<String, MenuRecipe> catalog = new LinkedHashMap<>();
        for (String name : recipes.getKeys(false)) {
            ConfigurationSection entry = section(recipes, name);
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
                        throw new IllegalArgumentException(entry.getCurrentPath() + " uses an unregistered ingredient " + item);
                    }
                    if (slots.putIfAbsent(item, slot) != null) {
                        throw new IllegalArgumentException(entry.getCurrentPath() + " repeats ingredient " + item);
                    }
                    min = Math.min(min, effort);
                    max = Math.max(max, effort);
                }
                total += ingredient.amount();
                if (total > PotController.MAX_INGREDIENTS) {
                    throw new IllegalArgumentException(entry.getCurrentPath() + " must use 1–9 portions");
                }
                stirs += min * ingredient.amount();
                maxStirs += max * ingredient.amount();
                if (ingredient.accepts().size() == 1) {
                    exact.put(ingredient.accepts().getFirst(), ingredient.amount());
                }
            }
            var result = entry.getConfigurationSection("result");
            // 第一轮炒锅文件把成品 ID 和容器写在菜谱同一层
            Dish dish = result == null
                    ? new Dish(key(entry.getString("result")), key(entry.getString("carrier", "minecraft:air")))
                    : new Dish(key(result.getString("item")), key(result.getString("carrier", "minecraft:air")));
            var menu = new MenuRecipe(name, ingredients, Map.copyOf(slots), dish, stirs, maxStirs, total);
            if (exact.size() != ingredients.size()) {
                byPortions.computeIfAbsent(total, ignored -> new ArrayList<>()).add(menu);
            } else if (byIngredients.putIfAbsent(Map.copyOf(exact), dish) != null) {
                throw new IllegalArgumentException(entry.getCurrentPath() + " repeats an ingredient combination");
            }
            catalog.put(name, menu);
        }
        double chance = config.getDouble("pot.shovel-damage-chance", -1);
        if (!(chance >= 0 && chance <= 1)) {
            throw new IllegalArgumentException("pot.shovel-damage-chance must be between 0 and 1");
        }
        byPortions.replaceAll((portions, candidates) -> List.copyOf(candidates));
        return new WokRecipes(integer(config, "pot.interaction-delay", 1, Integer.MAX_VALUE),
                integer(config, "pot.serve-ticks", 1, Integer.MAX_VALUE),
                integer(config, "pot.burn-ticks", 1, Integer.MAX_VALUE),
                chance, integer(config, "pot.animation-chunk-radius", 0, 32),
                new Dish(key(config.getString("pot.burnt-result")), key(config.getString("pot.burnt-carrier"))),
                new Dish(key(config.getString("pot.failed-result", "kaleidoscopecookery:suspicious_stir_fry")),
                        key(config.getString("pot.failed-carrier", "minecraft:bowl"))),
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

    private static List<Ingredient> ingredients(ConfigurationSection entry) {
        List<Ingredient> ingredients = new ArrayList<>();
        var fixed = entry.getConfigurationSection("ingredients");
        if (fixed != null) {
            for (String id : fixed.getKeys(false)) {
                ingredients.add(new Ingredient(List.of(key(id)), integer(fixed, id, 1, PotController.MAX_INGREDIENTS)));
            }
        } else {
            for (Object group : entry.getList("ingredients", List.of())) {
                if (!(group instanceof Map<?, ?> row)
                        || !(row.get("amount") instanceof Integer amount) || amount < 1 || amount > PotController.MAX_INGREDIENTS
                        || !(row.get("accepts") instanceof List<?> accepted) || accepted.isEmpty()) {
                    throw new IllegalArgumentException(entry.getCurrentPath() + ".ingredients requires amount and accepts");
                }
                List<Key> keys = new ArrayList<>(accepted.size());
                for (Object value : accepted) {
                    if (!(value instanceof String id)) {
                        throw new IllegalArgumentException(entry.getCurrentPath() + ".ingredients requires item IDs");
                    }
                    keys.add(key(id));
                }
                ingredients.add(new Ingredient(List.copyOf(keys), amount));
            }
        }
        if (ingredients.isEmpty()) {
            throw new IllegalArgumentException(entry.getCurrentPath() + " must use 1–9 portions");
        }
        return List.copyOf(ingredients);
    }

    int effort(Key item) {
        return foods.getOrDefault(item, 0);
    }

    private static YamlConfiguration loadYaml(File file) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException error) {
            throw new IllegalArgumentException("Cannot load " + file, error);
        }
        return yaml;
    }

    private static ConfigurationSection section(ConfigurationSection parent, String path) {
        return Objects.requireNonNull(parent.getConfigurationSection(path), "Missing mapping " + path);
    }

    private static int integer(ConfigurationSection config, String path, int minimum, int maximum) {
        int value = config.getInt(path);
        if (!config.isInt(path) || value < minimum || value > maximum) {
            throw new IllegalArgumentException(path + " must be an integer between " + minimum + " and " + maximum);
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
