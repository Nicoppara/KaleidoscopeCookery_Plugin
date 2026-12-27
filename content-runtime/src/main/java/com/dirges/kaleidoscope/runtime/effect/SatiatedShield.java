package com.dirges.kaleidoscope.runtime.effect;

import org.bukkit.configuration.ConfigurationSection;

/** Immutable snapshot for region threads. Values mirror GeneralConfig and SatiatedShieldEvent. */
public record SatiatedShield(boolean enabled, boolean disableWhenHungry, int minFood,
                             double reduction, double maximum, double minimum,
                             double exhaustionRate, double weaknessMultiplier, boolean absorbExcess) {
    public static final SatiatedShield DEFAULT = new SatiatedShield(true,true,4,1,64,0,2,2,true);
    public record Result(double damage, int exhaustion) {}

    public static SatiatedShield read(ConfigurationSection root) {
        var section = root.getConfigurationSection("satiated_shield");
        if (section == null) {
            if (root.contains("satiated_shield")) throw new IllegalArgumentException("satiated_shield 必须是配置段");
            return DEFAULT;
        }
        return new SatiatedShield(flag(section,"enabled",DEFAULT.enabled),
                flag(section,"disable_when_hungry",DEFAULT.disableWhenHungry),
                (int)number(section,"min_food_level",DEFAULT.minFood,1,20),
                number(section,"damage_reduction_percent",DEFAULT.reduction,0,1),
                number(section,"max_damage_reduction",DEFAULT.maximum,0,Integer.MAX_VALUE),
                number(section,"min_damage",DEFAULT.minimum,0,Integer.MAX_VALUE),
                number(section,"additional_exhaustion_per_damage",DEFAULT.exhaustionRate,0,40),
                number(section,"weakness_damage_multiplier",DEFAULT.weaknessMultiplier,1,Integer.MAX_VALUE),
                flag(section,"absorb_excess_damage",DEFAULT.absorbExcess));
    }

    private static boolean flag(ConfigurationSection s, String key, boolean fallback) {
        if (!s.contains(key)) return fallback;
        if (!s.isBoolean(key)) throw new IllegalArgumentException("satiated_shield."+key+" 必须为 true 或 false");
        return s.getBoolean(key);
    }

    private static double number(ConfigurationSection s,String key,double fallback,double min,double max) {
        if (!s.contains(key)) return fallback;
        if (s.get(key) instanceof Number value) {
            double n=value.doubleValue();
            if (n>=min && n<=max && (!key.equals("min_food_level") || n==Math.rint(n))) return n;
        }
        throw new IllegalArgumentException("satiated_shield."+key+" 超出范围或类型错误 ("+min+" ~ "+max+")");
    }

    SatiatedShield capped(double fraction, double points) {
        return new SatiatedShield(enabled, disableWhenHungry, minFood, Math.min(reduction, fraction),
                Math.min(maximum, points), minimum, exhaustionRate, weaknessMultiplier, absorbExcess);
    }

    public Result calculate(double damage,int food,boolean hungry,boolean weak) {
        if (!enabled || food<minFood || (hungry && disableWhenHungry) || reduction==0 || damage<=0)
            return new Result(damage,0);
        double reduced=Math.min(damage*reduction,maximum);
        if (damage>minimum) reduced=Math.min(reduced,damage-minimum);
        double multiplier=weak ? weaknessMultiplier : 1;
        int exhaustion=(int)(Math.round(reduced*exhaustionRate)*multiplier);
        if (!absorbExcess) reduced=Math.min(reduced,food*4.0/reduction/multiplier);
        return new Result(damage-reduced,exhaustion);
    }
}
