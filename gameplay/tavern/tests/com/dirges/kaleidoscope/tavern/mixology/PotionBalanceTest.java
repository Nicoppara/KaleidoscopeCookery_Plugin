package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PotionBalanceTest {
    private final Effect fast = new Effect("minecraft:speed", 1800, 1, 1);
    private final Effect longSpeed = new Effect("minecraft:speed", 9600, 0, 1);
    private final Effect wine = new Effect("kaleidoscope_tavern:vision", 7200, 2, .8);
    private final Set<String> ids = Set.of(fast.id());

    @Test void defaultsCapOnlyIdsFromPotions() {
        var rules = PotionBalance.read(k -> null);
        assertEquals(List.of(new Effect(fast.id(), 6000, 0, 1), new Effect(wine.id(), 8640, 2, .8)),
                MixologyRules.merge(List.of(fast, wine, longSpeed), 1.2, ids, rules));
        assertEquals(List.of(new Effect(fast.id(), 1800, 0, 1)),
                MixologyRules.merge(List.of(fast, fast), 1.2, ids, rules));
        assertEquals(MixologyRules.merge(List.of(fast, wine)), MixologyRules.merge(List.of(fast, wine), 1.2, Set.of(), rules));
    }

    @Test void disabledUsesOriginalMultiplierAndStacking() {
        var rules = PotionBalance.read(Map.of("shaker.potion-balance.enabled", false)::get);
        var inputs = List.of(longSpeed, longSpeed, longSpeed);
        assertEquals(List.of(new Effect(fast.id(), 34560, 0, 1)), MixologyRules.merge(inputs, 1.2, ids, rules));
        assertEquals(MixologyRules.merge(inputs, .7), MixologyRules.merge(inputs, .7, ids, rules));
    }

    @Test void configuredLimitsAndInstantEffects() {
        String prefix = "shaker.potion-balance.";
        var rules = PotionBalance.read(Map.of(prefix+"stack-duration", true,
                prefix+"duration-multiplier", .5, prefix+"max-duration-seconds", 0, prefix+"max-level", 0)::get);
        assertEquals(List.of(fast), MixologyRules.merge(List.of(fast, fast), 1.2, ids, rules));
        var instant = new Effect("minecraft:instant_health", 1, 0, 1);
        assertEquals(List.of(instant), MixologyRules.merge(List.of(instant), 1.2, Set.of(instant.id()), rules));
        assertThrows(IllegalArgumentException.class, () -> PotionBalance.read(Map.of(prefix+"max-level", 1.5)::get));
        assertThrows(IllegalArgumentException.class, () -> PotionBalance.read(Map.of(prefix+"enabled", "yes")::get));
        assertThrows(IllegalArgumentException.class, () -> PotionBalance.read(Map.of(prefix+"duration-multiplier", Double.NaN)::get));
    }
}
