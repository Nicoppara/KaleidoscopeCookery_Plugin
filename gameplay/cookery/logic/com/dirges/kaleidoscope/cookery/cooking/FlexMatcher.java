package com.dirges.kaleidoscope.cookery.cooking;

import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.libraries.adventure.text.format.TextDecoration;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 柔性配方匹配与成品构建 只吃传入的配方快照 不持有存储
public final class FlexMatcher {
    private FlexMatcher() {}

    public record Match(FlexFoodRecipe recipe, DishQuality quality, int portions) {}

    // 必需食材齐全后优先覆盖种类最多的配方 同组再按理想比例取最近邻
    public static Match bestMatch(List<FlexFoodRecipe> recipes, double minScore,
                                  ApplianceType type, List<Key> ingredientIds, Key liquid) {
        return bestMatch(recipes, minScore, type, ingredientIds, liquid, FoodGroupView.capture(), Map.of(), 0L);
    }

    static Match bestMatch(List<FlexFoodRecipe> recipes, double minScore,
                           ApplianceType type, List<Key> ingredientIds, Key liquid,
                           FoodGroupView groups, Map<FlexFoodRecipe, Ideal> compiled, long worldSeed) {
        return bestMatch(recipes, minScore, type, ingredientIds, liquid, groups, compiled, worldSeed, null);
    }

    static Match bestMatch(List<FlexFoodRecipe> recipes, double minScore,
                           ApplianceType type, List<Key> ingredientIds, Key liquid,
                           FoodGroupView groups, Map<FlexFoodRecipe, Ideal> compiled, long worldSeed,
                           BitSet candidates) {
        if (ingredientIds.isEmpty() || recipes.isEmpty()) {
            return null;
        }
        // 两个开关组合出四种视图 一次烹饪里锅内食材不变 按组合建一次复用
        View[] views = new View[4];

        FlexFoodRecipe best = null;
        View bestView = null;
        Ideal bestIdeal = null;
        double bestCos = -1;
        int bestSpecificity = -1;
        // The indexed snapshot is random access. Keep iteration for arbitrary caller-supplied lists.
        var all = candidates == null ? recipes.iterator() : null;
        int next = candidates == null ? -1 : candidates.nextSetBit(0);
        while (all == null ? next >= 0 : all.hasNext()) {
            FlexFoodRecipe recipe;
            if (all == null) {
                recipe = recipes.get(next);
                next = candidates.nextSetBit(next + 1);
            } else {
                recipe = all.next();
            }
            if (recipe.cook() != type || recipe.norm() <= 0) {
                continue;
            }
            if (!recipe.liquids().isEmpty() && (liquid == null || !recipe.liquids().contains(liquid))) {
                continue;
            }
            View view = view(views, ingredientIds, recipe, groups);
            if (view.norm() <= 0) {
                continue;
            }
            Ideal ideal = compiled.get(recipe);
            if (ideal == null) ideal = ideal(recipe, view.canonical(), groups);
            if (ideal.norm() <= 0 || !hasAllRequired(view, ideal)) {
                continue;
            }
            if (!recipe.allowExtraIngredients() && view.counts().size() != ideal.weights().size()) {
                continue;
            }
            double cos = cosine(view, ideal);
            int specificity = ideal.weights().size();
            // 同分时按注册顺序取先者 配置顺序就是最终优先级
            if (specificity > bestSpecificity || specificity == bestSpecificity && cos > bestCos) {
                bestSpecificity = specificity;
                bestCos = cos;
                best = recipe;
                bestView = view;
                bestIdeal = ideal;
            }
        }
        if (best == null || bestCos < minScore) {
            return null;
        }

        int[] counts = new int[bestIdeal.weights().size()];
        int index = 0;
        for (Key key : bestIdeal.weights().keySet()) counts[index++] = bestView.counts().get(key);
        int hash = best.id().namespace().hashCode() * 31 + best.id().value().hashCode();
        DishQuality quality = DishQuality.evaluate(worldSeed, hash, counts);
        return new Match(best, quality, quality.multiplier());
    }

    // 与 View 同一套键下的理想配比 等效关闭时就是 perfect 本身
    private record View(Map<Key, Integer> counts, double norm, boolean canonical) {}
    static record Ideal(Map<Key, Integer> weights, double norm) {
        Ideal { weights = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(weights)); }
    }

    static Ideal compile(FlexFoodRecipe recipe, FoodGroupView groups) {
        return ideal(recipe, recipe.useEquivalentFoods() && groups.hasEquivalents(), groups);
    }

    private static View view(View[] cache, List<Key> ingredientIds, FlexFoodRecipe recipe, FoodGroupView groups) {
        boolean equivalent = recipe.useEquivalentFoods() && groups.hasEquivalents();
        boolean seasoning = recipe.useSeasonings() && groups.hasSeasonings();
        int index = (equivalent ? 1 : 0) | (seasoning ? 2 : 0);
        if (cache[index] != null) {
            return cache[index];
        }
        Map<Key, Integer> counts = new HashMap<>();
        for (Key ingredient : ingredientIds) {
            if (seasoning && groups.isSeasoning(ingredient)) {
                continue;
            }
            counts.merge(equivalent ? groups.canonical(ingredient) : ingredient, 1, Integer::sum);
        }
        double norm = norm(counts.values());
        // 一锅全是调味品 这条视图下没有有效食材 用它的配方一律不成立
        View built = new View(counts, norm, equivalent);
        cache[index] = built;
        return built;
    }

    // 同一等效组里的两种必需食材会被归并成一项 权重相加 范数必须跟着重算
    private static Ideal ideal(FlexFoodRecipe recipe, boolean canonical, FoodGroupView groups) {
        if (!canonical) {
            return new Ideal(recipe.perfect(), recipe.norm());
        }
        Map<Key, Integer> weights = new java.util.LinkedHashMap<>(recipe.perfect().size());
        for (Map.Entry<Key, Integer> e : recipe.perfect().entrySet()) {
            weights.merge(groups.canonical(e.getKey()), e.getValue(), Integer::sum);
        }
        return new Ideal(weights, norm(weights.values()));
    }

    private static double norm(Iterable<Integer> values) {
        double square = 0;
        for (int value : values) {
            square += (double) value * value;
        }
        return Math.sqrt(square);
    }

    private static boolean hasAllRequired(View view, Ideal ideal) {
        for (Key ingredient : ideal.weights().keySet()) {
            if (!view.counts().containsKey(ingredient)) {
                return false;
            }
        }
        return true;
    }

    private static double cosine(View view, Ideal ideal) {
        double dot = 0;
        for (Map.Entry<Key, Integer> e : ideal.weights().entrySet()) {
            dot += (double) e.getValue() * view.counts().get(e.getKey());
        }
        return dot / (view.norm() * ideal.norm());
    }

    public static Item buildDish(Match match) {
        return buildDish(match.recipe().result(), match.quality());
    }

    static Item buildDish(Key result, DishQuality quality) {
        Item item = InventoryUtils.createOrEmpty(result);
        if (ItemUtils.isEmpty(item)) {
            return null;
        }
        Component base = item.hoverNameComponent()
                .orElseGet(() -> Component.translatable(itemTranslationKey(result)));
        Component name = base.colorIfAbsent(NamedTextColor.NAMES.value(quality.color()))
                .decoration(TextDecoration.ITALIC, false);
        item.customNameComponent(name);

        Component lore = Component.translatable(quality.translationKey())
                .color(NamedTextColor.NAMES.value(quality.color()))
                .decoration(TextDecoration.ITALIC, false);
        item.loreComponent(List.of(lore));

        return item;
    }

    private static String itemTranslationKey(Key key) {
        return "item." + key.namespace() + "." + key.value();
    }
}
