package net.kaleidoscope.cookery.recipe;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static net.kaleidoscope.cookery.config.CookeryYaml.integer;
import static net.kaleidoscope.cookery.config.CookeryYaml.key;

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

    public static void checkOverlap(CookingRecipe recipe, List<CookingRecipe> candidates, SectionNode entry) {
        for (CookingRecipe candidate : candidates) {
            if (recipe.overlaps(candidate)) {
                throw new IllegalArgumentException(entry.route() + " overlaps recipe " + candidate.id());
            }
        }
    }

    private boolean overlaps(CookingRecipe other) {
        // 展开为最多九个份位，两个份位接受同一物品时才能配对
        int[] otherPortions = new int[other.ingredients.size()];
        int first = 0;
        for (int slot = 0; slot < otherPortions.length; slot++) {
            int amount = other.ingredients.get(slot).amount();
            otherPortions[slot] = ((1 << amount) - 1) << first;
            first += amount;
        }
        int[] options = new int[portions];
        int portion = 0;
        for (Ingredient ingredient : ingredients) {
            int shares = 0;
            for (Key item : ingredient.accepts()) {
                int slot = other.slot(item);
                if (slot >= 0) shares |= otherPortions[slot];
            }
            Arrays.fill(options, portion, portion + ingredient.amount(), shares);
            portion += ingredient.amount();
        }
        int[] matched = new int[portions];
        Arrays.fill(matched, -1);
        int[] visited = new int[portions];
        for (int i = 0; i < portions; i++) {
            if (!matchPortion(i, options, matched, visited, i + 1)) return false;
        }
        return true;
    }

    private static boolean matchPortion(int portion, int[] options, int[] matched, int[] visited, int pass) {
        for (int remaining = options[portion]; remaining != 0; remaining &= remaining - 1) {
            int target = Integer.numberOfTrailingZeros(remaining);
            if (visited[target] == pass) continue;
            visited[target] = pass;
            if (matched[target] == -1 || matchPortion(matched[target], options, matched, visited, pass)) {
                matched[target] = portion;
                return true;
            }
        }
        return false;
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

}
