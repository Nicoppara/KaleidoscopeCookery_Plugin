package com.dirges.kaleidoscope.runtime.effect;

import java.util.Locale;

/**
 * Semantic category for a custom status effect, matching Minecraft's MobEffectCategory.
 */
public enum EffectDisposition {
    BENEFICIAL,
    HARMFUL,
    NEUTRAL;

    private final String wireName = name().toLowerCase(Locale.ROOT);

    public String wireName() {
        return wireName;
    }

    public static EffectDisposition fromName(String name) {
        if (name == null) {
            return NEUTRAL;
        }
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "beneficial" -> BENEFICIAL;
            case "harmful" -> HARMFUL;
            default -> NEUTRAL;
        };
    }
}
