package net.kaleidoscope.cookery.recipe;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record CookingRecipe(String id, List<Ingredient> ingredients, Map<Key, Integer> slots, Dish dish,
                            int stirs, int maxStirs, int portions, Key liquid, int cookTicks) {
    public static final int MAX_PORTIONS = 9;

    public record Dish(Key item, Key carrier) {}
    public record Ingredient(List<Key> accepts, int amount) {}
    public int slot(Key item) {
        return slots.getOrDefault(item, -1);
    }

    public boolean matches(Map<Key, Integer> counts, int loaded) {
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

    public static Dish result(SectionNode entry) {
        var result = entry.getSectionOrNull(Route.from("result"));
        // 早期配置把容器写在菜谱同一层
        return result == null
                ? new Dish(key(entry.getString(Route.from("result"))), key(entry.getStringOrDefault("minecraft:air", Route.from("carrier"))))
                : new Dish(key(result.getString(Route.from("item"))), key(result.getStringOrDefault("minecraft:air", Route.from("carrier"))));
    }

    public static List<Ingredient> ingredients(SectionNode entry) {
        List<Ingredient> ingredients = new ArrayList<>();
        var fixed = entry.getSectionOrNull(Route.from("ingredients"));
        if (fixed != null) {
            for (Object rawId : fixed.value().keySet()) {
                String id = rawId.toString();
                ingredients.add(new Ingredient(List.of(key(id)), integer(fixed, id, 1, MAX_PORTIONS)));
            }
        } else {
            for (Map<?, ?> row : entry.getMapList(Route.from("ingredients"))) {
                if (!(row.get("amount") instanceof Integer amount) || amount < 1 || amount > MAX_PORTIONS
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

    public static SectionNode section(SectionNode parent, String key) {
        var section = parent.getSectionOrNull(Route.from(key));
        if (section == null) {
            throw new IllegalArgumentException("Missing mapping " + parent.route().add(key));
        }
        return section;
    }

    public static int integer(SectionNode config, String key, int minimum, int maximum) {
        if (!(config.getValue(Route.from(key)) instanceof Integer value) || value < minimum || value > maximum) {
            throw new IllegalArgumentException(config.route().add(key) + " must be an integer between " + minimum + " and " + maximum);
        }
        return value;
    }

    public static Key key(String raw) {
        if (raw == null || !raw.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) {
            throw new IllegalArgumentException("Invalid item ID " + raw);
        }
        return Key.of(raw);
    }
}
