package com.dirges.kaleidoscope.tavern.vineyard;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;

public record VineGrowthClimate(float chance, float coldBelow, float hotAbove, float boostedChance) {
    public VineGrowthClimate {
        if (!Float.isFinite(chance) || chance < 0 || chance > 1 || !Float.isFinite(boostedChance) || boostedChance < 0 || boostedChance > 1)
            throw new IllegalArgumentException("Grape growth chances must be 0..1");
        if (Float.isNaN(coldBelow) || Float.isNaN(hotAbove)) throw new IllegalArgumentException("Invalid grape climate threshold");
    }
    public static VineGrowthClimate parse(ConfigSection section) {
        return new VineGrowthClimate(section.getFloat("chance", .25f), section.getFloat("cold_below", Float.NEGATIVE_INFINITY),
                section.getFloat("hot_above", Float.POSITIVE_INFINITY), section.getFloat("boosted_chance", .8f));
    }
    public float chance(float baseTemperature) { return baseTemperature < coldBelow || baseTemperature > hotAbove ? boostedChance : chance; }
}
