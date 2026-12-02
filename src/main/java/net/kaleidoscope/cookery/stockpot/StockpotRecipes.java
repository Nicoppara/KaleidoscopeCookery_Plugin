package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.kaleidoscope.cookery.recipe.CookingRecipe.Dish;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.kaleidoscope.cookery.recipe.CookingRecipe.integer;
import static net.kaleidoscope.cookery.recipe.CookingRecipe.key;
import static net.kaleidoscope.cookery.recipe.CookingRecipe.section;

public final class StockpotRecipes {
    private record IngredientGroup(int amount, Set<Key> accepts) {}

    private final Map<String, CookingRecipe> catalog;
    private final Map<StockpotController.Liquid, Map<Integer, List<CookingRecipe>>> byLiquid;
    private final Set<Key> accepted;
    private final Dish failed;
    private final int failedTicks;

    private StockpotRecipes(Map<String, CookingRecipe> catalog,
                           Map<StockpotController.Liquid, Map<Integer, List<CookingRecipe>>> byLiquid,
                           Set<Key> accepted, Dish failed, int failedTicks) {
        this.catalog = Collections.unmodifiableMap(catalog);
        this.byLiquid = byLiquid;
        this.accepted = accepted;
        this.failed = failed;
        this.failedTicks = failedTicks;
    }

    public static StockpotRecipes load(SectionNode yaml) {
        var recipes = section(yaml, "recipes");
        var catalog = new LinkedHashMap<String, CookingRecipe>();
        var byLiquid = new EnumMap<StockpotController.Liquid, Map<Integer, List<CookingRecipe>>>(StockpotController.Liquid.class);
        Set<Key> accepted = new HashSet<>();
        var signatures = new EnumMap<StockpotController.Liquid, Map<Set<IngredientGroup>, String>>(StockpotController.Liquid.class);
        for (Object rawName : recipes.value().keySet()) {
            String name = rawName.toString();
            var entry = section(recipes, name);
            Key liquidId = key(entry.getString(Route.from("liquid")));
            var liquid = StockpotController.Liquid.fromBucket(liquidId);
            if (liquid == null) {
                throw new IllegalArgumentException(entry.route() + ".liquid must be a water or lava bucket");
            }
            var ingredients = CookingRecipe.ingredients(entry);
            Map<Key, Integer> slots = new HashMap<>();
            int portions = 0;
            for (int slot = 0; slot < ingredients.size(); slot++) {
                var ingredient = ingredients.get(slot);
                portions += ingredient.amount();
                for (Key item : ingredient.accepts()) {
                    if (slots.putIfAbsent(item, slot) != null) {
                        throw new IllegalArgumentException(entry.route() + " repeats ingredient " + item);
                    }
                }
            }
            if (portions > CookingRecipe.MAX_PORTIONS) {
                throw new IllegalArgumentException(entry.route() + " must use 1–9 portions");
            }
            var recipe = new CookingRecipe(name, ingredients, Map.copyOf(slots), CookingRecipe.result(entry),
                    0, 0, portions, liquidId, integer(entry, "cook-ticks", 1, Integer.MAX_VALUE));
            // 查重忽略食材组和替换项的顺序，菜单仍使用原配置顺序
            Set<IngredientGroup> signature = new HashSet<>();
            for (var ingredient : ingredients) {
                signature.add(new IngredientGroup(ingredient.amount(), Set.copyOf(ingredient.accepts())));
            }
            String duplicate = signatures.computeIfAbsent(liquid, ignored -> new HashMap<>())
                    .putIfAbsent(signature, name);
            if (duplicate != null) {
                throw new IllegalArgumentException(entry.route() + " repeats " + duplicate);
            }
            byLiquid.computeIfAbsent(liquid, ignored -> new HashMap<>())
                    .computeIfAbsent(portions, ignored -> new ArrayList<>()).add(recipe);
            catalog.put(name, recipe);
            accepted.addAll(slots.keySet());
        }
        var failed = section(yaml, "failed");
        return new StockpotRecipes(catalog, byLiquid, Set.copyOf(accepted), CookingRecipe.result(failed),
                integer(failed, "cook-ticks", 1, Integer.MAX_VALUE));
    }

    public Map<String, CookingRecipe> catalog() {
        return catalog;
    }

    boolean accepts(Key item) {
        return accepted.contains(item);
    }

    Dish failed() {
        return failed;
    }

    int failedTicks() {
        return failedTicks;
    }

    CookingRecipe match(StockpotController.Liquid liquid, Map<Key, Integer> counts, int portions) {
        var recipes = byLiquid.get(liquid);
        var candidates = recipes == null ? null : recipes.get(portions);
        if (candidates != null) {
            for (int i = 0; i < candidates.size(); i++) {
                CookingRecipe recipe = candidates.get(i);
                if (recipe.matches(counts, portions)) {
                    return recipe;
                }
            }
        }
        return null;
    }
}
