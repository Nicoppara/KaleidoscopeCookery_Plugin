package com.dirges.kaleidoscope.tavern.mixology;

import java.util.function.Function;

/** Limits apply to effect IDs contributed by a potion, only when pouring a signature. */
public record PotionBalance(boolean enabled, boolean stackDuration, double multiplier,
                            int maxSeconds, int maxLevel) {
    public static final PotionBalance DEFAULT = new PotionBalance(true, false, 1, 300, 1);
    public static final PotionBalance ORIGINAL = new PotionBalance(false, true, 1.2, 0, 0);
    private static final String PREFIX = "shaker.potion-balance.";

    public PotionBalance {
        if (!Double.isFinite(multiplier) || multiplier < .1 || multiplier > 10)
            throw new IllegalArgumentException(PREFIX + "duration-multiplier must be 0.1..10");
        if (maxSeconds < 0 || maxSeconds > Integer.MAX_VALUE / 20 || maxLevel < 0 || maxLevel > 256)
            throw new IllegalArgumentException(PREFIX + "invalid duration or level limit");
    }

    public static PotionBalance read(Function<String, Object> config) {
        return new PotionBalance(flag(config, PREFIX + "enabled", DEFAULT.enabled),
                flag(config, PREFIX + "stack-duration", DEFAULT.stackDuration),
                number(config, "duration-multiplier", DEFAULT.multiplier),
                integer(config, "max-duration-seconds", DEFAULT.maxSeconds),
                integer(config, "max-level", DEFAULT.maxLevel));
    }

    public static boolean flag(Function<String, Object> config, String key, boolean fallback) {
        Object value = config.apply(key);
        if (value == null) return fallback;
        if (value instanceof Boolean flag) return flag;
        throw new IllegalArgumentException(key + " must be true or false");
    }

    private static double number(Function<String, Object> config, String key, double fallback) {
        Object value = config.apply(PREFIX + key);
        if (value == null) return fallback;
        if (value instanceof Number n) return n.doubleValue();
        throw new IllegalArgumentException(PREFIX + key + " must be a number");
    }

    private static int integer(Function<String, Object> config, String key, int fallback) {
        double value = number(config, key, fallback);
        if (value != (int) value) throw new IllegalArgumentException(PREFIX + key + " must be an integer");
        return (int) value;
    }
}
