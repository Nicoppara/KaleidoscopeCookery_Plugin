package com.dirges.kaleidoscope.grilling.consumption;

import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

record GrillingBalance(List<Double> chances, List<Double> health) {
    static GrillingBalance read(ConfigurationSection config) {
        return new GrillingBalance(
                levels(config, "effects.invincible.chance-percent-by-level", 100, List.of(100d)),
                levels(config, "effects.dragon-blood.max-health-by-level", 1024, List.of(6d,10d)));
    }

    private static List<Double> levels(ConfigurationSection config, String path, double max, List<Double> fallback) {
        var values=config.getList(path);
        if(values==null || values.isEmpty()) return fallback;
        var result=new java.util.ArrayList<Double>();
        for(var value:values) {
            if(!(value instanceof Number number) || !Double.isFinite(number.doubleValue())
                    || number.doubleValue()<0 || number.doubleValue()>max) return fallback;
            result.add(number.doubleValue());
        }
        return List.copyOf(result);
    }

    boolean immune(int amplifier, double roll) {
        return immune(amplifier, roll, 1);
    }

    boolean immune(int amplifier, double roll, double cap) {
        return amplifier>=0 && roll < cap && roll < chances.get(Math.min(amplifier,chances.size()-1))/100;
    }

    double bonus(int amplifier) {
        return amplifier<0 ? 0 : health.get(Math.min(amplifier,health.size()-1));
    }
}
