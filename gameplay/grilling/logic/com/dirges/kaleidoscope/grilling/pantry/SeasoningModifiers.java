package com.dirges.kaleidoscope.grilling.pantry;

import java.util.List;
import java.util.Set;

public final class SeasoningModifiers {
    public static final int CAPACITY = 8, MAX_USES = 16;
    public record Counts(int duration, int speed, int strength, int totem, int vitality, int numbness) { }

    static Counts summarize(List<String> ingredients, java.util.Map<String, SeasoningIngredients.Ingredient> index) {
        int duration = 0, speed = 0, strength = 0, totem = 0, vitality = 0, numbness = 0;
        for (String id : ingredients) {
            var ingredient = index.get(id);
            if (ingredient == null) continue;
            switch (ingredient.kind()) {
                case "duration" -> duration++;
                case "speed" -> speed++;
                case "strength" -> strength++;
                case "totem" -> totem++;
                case "vitality" -> vitality++;
                case "numbness" -> numbness++;
            }
        }
        return new Counts(duration, speed, strength, totem, vitality, numbness);
    }

    private SeasoningModifiers() { }
    public static boolean hasBase(List<String> ingredients, Set<String> required) { return !required.isEmpty() && ingredients.containsAll(required); }
    public static int remainingLayers(int used) { return Math.min(8, (MAX_USES - Math.clamp(used, 0, MAX_USES) + 1) / 2); }
    public static int multiplier(long durationIngredients) { return durationIngredients >= 4 ? 4 : durationIngredients > 0 ? 2 : 1; }
    public static int amplifier(long ingredients) { return ingredients >= 4 ? 1 : 0; }
    public static int usedAfter(int used, int affected) {
        if (used < 0 || used > MAX_USES || affected < 1 || affected > MAX_USES - used) throw new IllegalArgumentException("Not enough seasoning for this operation");
        return used + affected;
    }
}
