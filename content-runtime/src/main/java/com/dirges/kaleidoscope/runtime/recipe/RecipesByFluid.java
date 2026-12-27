package com.dirges.kaleidoscope.runtime.recipe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Stable candidate order, including recipes with fluid but no solid input. */
public final class RecipesByFluid<R> {
    private final Map<String, Map<Integer, List<R>>> buckets;

    public RecipesByFluid(Iterable<R> recipes, Function<R, String> fluid, ToIntFunction<R> size) {
        Map<String, Map<Integer, List<R>>> grouped = new HashMap<>();
        for (R recipe : recipes) {
            grouped.computeIfAbsent(fluid.apply(recipe), ignored -> new HashMap<>())
                    .computeIfAbsent(size.applyAsInt(recipe), ignored -> new ArrayList<>()).add(recipe);
        }
        // Freeze each size index after loading. Keep the outer map compatible with null fluids.
        grouped.replaceAll((key, counts) -> {
            counts.replaceAll((count, candidates) -> List.copyOf(candidates));
            return Map.copyOf(counts);
        });
        this.buckets = grouped;
    }

    public List<R> candidates(String fluid, int size) {
        var sizes = this.buckets.get(fluid);
        return sizes == null ? List.of() : sizes.getOrDefault(size, List.of());
    }
}
