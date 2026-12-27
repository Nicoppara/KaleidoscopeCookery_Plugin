package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import java.util.*;
import com.dirges.kaleidoscope.tavern.cellar.BrewingSettings;

/** The original release windows and CocktailEffectHelper's seconds-based merge. */
public final class MixologyRules {
    public enum Result { NONE, MYSTERY, SIGNATURE, RECIPE }
    private MixologyRules() { }
    public static Result result(int ticks) {
        return result(ticks, BrewingSettings.DEFAULT.shaker());
    }
    public static Result result(int ticks, BrewingSettings.Shaker rules) {
        if (ticks < rules.minimumTicks()) return Result.NONE;
        if (ticks < rules.signatureStart()) return Result.MYSTERY;
        if (ticks < rules.recipeStart()) return Result.SIGNATURE;
        if (ticks < rules.recipeEnd()) return Result.RECIPE;
        return Result.MYSTERY;
    }
    public static List<Effect> merge(List<Effect> ingredients) {
        return merge(ingredients, BrewingSettings.DEFAULT.shaker().durationMultiplier());
    }
    public static List<Effect> merge(List<Effect> ingredients, double multiplier) {
        return merge(ingredients, multiplier, Set.of(), PotionBalance.ORIGINAL);
    }

    static List<Effect> merge(List<Effect> ingredients, double multiplier, Set<String> potionIds, PotionBalance rules) {
        if (!Double.isFinite(multiplier) || multiplier < 0.1 || multiplier > 10)
            throw new IllegalArgumentException("Invalid signature duration multiplier");
        var totals = new LinkedHashMap<String, Blend>();
        for (Effect effect : ingredients) totals.computeIfAbsent(effect.id(), ignored -> new Blend()).add(effect);
        var result = new ArrayList<Effect>(totals.size());
        totals.forEach((id, blend) -> result.add(blend.finish(id, multiplier, rules.enabled() && potionIds.contains(id) ? rules : null)));
        return List.copyOf(result);
    }

    private static final class Blend {
        long seconds;
        int longest;
        int level;
        double chance;

        void add(Effect effect) {
            longest = Math.max(longest, effect.ticks() / 20);
            seconds = Math.addExact(seconds, effect.ticks() / 20);
            level = Math.max(level, effect.amplifier());
            chance = Math.max(chance, effect.probability());
        }

        Effect finish(String id, double multiplier, PotionBalance limits) {
            long base = limits != null && !limits.stackDuration() ? longest : seconds;
            if (limits != null) multiplier = limits.multiplier();
            // The mod truncates each ingredient to seconds, then scales with a float.
            long duration = (long) (multiplier == 1.2 ? base * 1.2f : base * multiplier);
            if (limits != null && limits.maxSeconds() > 0) duration = Math.min(duration, limits.maxSeconds());
            int amplifier = limits != null && limits.maxLevel() > 0 ? Math.min(level, limits.maxLevel() - 1) : level;
            int ticks = duration > Integer.MAX_VALUE / 20 ? Integer.MAX_VALUE : Math.max(1, (int) duration * 20);
            return new Effect(id, ticks, amplifier, chance);
        }
    }

    public static int mixColors(List<Integer> colors) {
        if (colors.isEmpty()) return 0xffffff;
        long red = 0, green = 0, blue = 0;
        for (int color : colors) { red += color >> 16 & 255; green += color >> 8 & 255; blue += color & 255; }
        return (int) (red / colors.size()) << 16 | (int) (green / colors.size()) << 8 | (int) (blue / colors.size());
    }
}
