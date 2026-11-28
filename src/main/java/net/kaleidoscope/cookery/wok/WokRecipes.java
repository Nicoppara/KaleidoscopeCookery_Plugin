package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

record WokRecipes(int delay, int serveTicks, int burnTicks, double damageChance, int animationRadius,
                  Dish burnt, Dish failed, Map<Map<Key, Integer>, Dish> recipes, Map<String, MenuRecipe> catalog, Map<Key, Integer> foods) {
    record Dish(Key item, Key carrier) {}
    record MenuRecipe(String id, Map<Key, Integer> ingredients, Dish dish, int stirs) {}

    static WokRecipes load(ConfigurationSection config, File foodsFile, File recipesFile) {
        var foodSection = section(loadYaml(foodsFile), "ingredients");
        Map<Key, Integer> foods = new HashMap<>();
        for (String id : foodSection.getKeys(false)) {
            var food = section(foodSection, id);
            foods.put(key(id), integer(food, "stirs", 1, Integer.MAX_VALUE / PotController.MAX_INGREDIENTS));
        }
        var recipes = section(loadYaml(recipesFile), "recipes");
        Map<Map<Key, Integer>, Dish> byIngredients = new HashMap<>();
        Map<String, MenuRecipe> catalog = new LinkedHashMap<>();
        for (String name : recipes.getKeys(false)) {
            ConfigurationSection entry = section(recipes, name);
            ConfigurationSection inputs = section(entry, "ingredients");
            Map<Key, Integer> counts = new LinkedHashMap<>();
            int stirs = 0;
            int total = 0;
            for (String key : inputs.getKeys(false)) {
                int count = integer(inputs, key, 1, PotController.MAX_INGREDIENTS);
                Key item = key(key);
                if (!foods.containsKey(item)) {
                    throw new IllegalArgumentException(inputs.getCurrentPath() + " uses an unregistered ingredient " + key);
                }
                counts.put(item, count);
                stirs += foods.get(item) * count;
                total += count;
            }
            if (total < 1 || total > PotController.MAX_INGREDIENTS) {
                throw new IllegalArgumentException(entry.getCurrentPath() + " must use 1–9 ingredients");
            }
            var result = entry.getConfigurationSection("result");
            // 第一轮炒锅文件把成品 ID 和容器写在菜谱同一层
            Dish dish = result == null
                    ? new Dish(key(entry.getString("result")), key(entry.getString("carrier", "minecraft:air")))
                    : new Dish(key(result.getString("item")), key(result.getString("carrier", "minecraft:air")));
            Map<Key, Integer> signature = Collections.unmodifiableMap(counts);
            if (byIngredients.putIfAbsent(signature, dish) != null) {
                throw new IllegalArgumentException(entry.getCurrentPath() + " repeats an ingredient combination");
            }
            catalog.put(name, new MenuRecipe(name, signature, dish, stirs));
        }
        double chance = config.getDouble("pot.shovel-damage-chance", -1);
        if (!(chance >= 0 && chance <= 1)) {
            throw new IllegalArgumentException("pot.shovel-damage-chance must be between 0 and 1");
        }
        return new WokRecipes(integer(config, "pot.interaction-delay", 1, Integer.MAX_VALUE),
                integer(config, "pot.serve-ticks", 1, Integer.MAX_VALUE),
                integer(config, "pot.burn-ticks", 1, Integer.MAX_VALUE),
                chance, integer(config, "pot.animation-chunk-radius", 0, 32),
                new Dish(key(config.getString("pot.burnt-result")), key(config.getString("pot.burnt-carrier"))),
                new Dish(key(config.getString("pot.failed-result", "kaleidoscopecookery:suspicious_stir_fry")),
                        key(config.getString("pot.failed-carrier", "minecraft:bowl"))),
                Map.copyOf(byIngredients), Collections.unmodifiableMap(catalog), Map.copyOf(foods));
    }

    Dish match(List<Item> input) {
        Map<Key, Integer> counts = new HashMap<>();
        for (int i = 0; i < input.size(); i++) {
            counts.merge(input.get(i).id(), 1, Integer::sum);
        }
        return recipes.get(counts);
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
