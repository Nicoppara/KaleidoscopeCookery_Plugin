package com.dirges.kaleidoscope.cookery.cooking;

import java.util.*;
import net.momirealms.craftengine.core.util.Key;

/** An immutable view built at publication time. Multiple batch sizes of one dish share a menu entry. */
public final class SourceCookbook {
    public record Variant(ExactFoodRecipe recipe, boolean proportional) {
        public List<Key> options(int slot) {
            var primary = recipe.ingredients().get(slot);
            if (recipe.choices().isEmpty()) return List.of(primary);
            var items = recipe.choices().get(slot);
            if (items.size() == 1) return List.of(primary);
            var options = new ArrayList<>(items);
            options.sort(Comparator.comparing((Key key) -> !primary.equals(key)).thenComparing(Key::asString));
            return List.copyOf(options);
        }
    }

    private final Map<ApplianceType, Map<Key, List<Variant>>> byAppliance = new EnumMap<>(ApplianceType.class);
    private final Map<ApplianceType, List<FlexFoodRecipe>> additional = new EnumMap<>(ApplianceType.class);
    private final Map<Key, FlexFoodRecipe> byId = new HashMap<>();

    SourceCookbook(List<ExactFoodRecipe> exact, List<ExactFoodRecipe> proportional,
                   List<FlexFoodRecipe> legacy, ProportionalRecipes prepared) {
        for (var recipe : exact) add(recipe, false, recipe.displayRecipe());
        for (var recipe : proportional) add(recipe, true, prepared.display(recipe.id()));
        for (var recipe : legacy) {
            byId.putIfAbsent(recipe.id(), recipe);
            if (!covers(recipe)) additional.computeIfAbsent(recipe.cook(), ignored -> new ArrayList<>()).add(recipe);
        }
        additional.replaceAll((cook, meals) -> List.copyOf(meals));
        var order = Comparator.comparing(Variant::proportional)
                .thenComparingInt(entry -> entry.recipe().ingredients().size())
                .thenComparing(entry -> entry.recipe().id().asString());
        byAppliance.replaceAll((cook, dishes) -> {
            dishes.replaceAll((result, variants) -> {
                variants.sort(order);
                return List.copyOf(variants);
            });
            return Collections.unmodifiableMap(dishes);
        });
    }

    private void add(ExactFoodRecipe recipe, boolean proportional, FlexFoodRecipe display) {
        byId.putIfAbsent(recipe.id(), display);
        byAppliance.computeIfAbsent(recipe.cook(), ignored -> new TreeMap<>(Comparator.comparing(Key::asString)))
                .computeIfAbsent(recipe.result(), ignored -> new ArrayList<>()).add(new Variant(recipe, proportional));
    }

    public Map<Key, List<Variant>> dishes(ApplianceType cook) {
        return byAppliance.getOrDefault(cook, Map.of());
    }

    public List<FlexFoodRecipe> additional(ApplianceType cook) {
        return additional.getOrDefault(cook, List.of());
    }

    FlexFoodRecipe find(Key id) { return byId.get(id); }

    /** Preserve distinct server recipes even when they happen to have the same result. */
    private boolean covers(FlexFoodRecipe legacy) {
        var entries = dishes(legacy.cook()).get(legacy.result());
        if (entries == null || legacy.totalWeight() > 9) return false;
        var ids = new ArrayList<Key>(legacy.perfect().keySet());
        var inputs = new ArrayList<Key>();
        legacy.perfect().forEach((key, count) -> {
            for (int i = 0; i < Math.min(9, count); i++) inputs.add(key);
        });
        for (var variant : entries) {
            var recipe = variant.recipe();
            if (!Objects.equals(recipe.carrier(), legacy.carrier())) continue;
            var check = variant.proportional() ? ids : inputs;
            if (legacy.liquids().isEmpty() ? recipe.matches(legacy.cook(), check, null)
                    : legacy.liquids().stream().allMatch(liquid -> recipe.matches(legacy.cook(), check, liquid))) return true;
        }
        return false;
    }
}
