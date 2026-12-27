package com.dirges.kaleidoscope.grilling.skewers;

import java.util.List;

/** Nutrition and actual saturation points, matching SecretSkewerItem's weighted formula. */
public record SkewerFoodValues(int nutrition, double saturation) {
    public static SkewerFoodValues combine(List<SkewerFoodValues> values, boolean duplicate, boolean cooked) {
        return combine(values, java.util.function.Function.identity(), duplicate, cooked);
    }

    static <T> SkewerFoodValues combine(List<T> ingredients,
            java.util.function.Function<T, SkewerFoodValues> lookup, boolean duplicate, boolean cooked) {
        int total = 0;
        double saturation = 0, correction = 0;
        for (T ingredient : ingredients) {
            var value = lookup.apply(ingredient);
            if (value == null) continue;
            total += value.nutrition;
            // Keep the compensated sum used by DoubleStream.sum.
            double adjusted = value.saturation - correction;
            double next = saturation + adjusted;
            correction = (next - saturation) - adjusted;
            saturation = next;
        }
        if (total <= 0) return new SkewerFoodValues(1, 0);
        float coefficient = 0.6f * (duplicate ? 0.8f : 1f);
        int nutrition = Math.max(1, (int) Math.floor(total * coefficient));
        double modifier = (saturation - correction) * 0.5 / total;
        if (!cooked) { nutrition = Math.max(1, (int) Math.floor(nutrition * 0.5)); modifier *= 0.5; }
        return new SkewerFoodValues(nutrition, nutrition * 2 * modifier);
    }
}
