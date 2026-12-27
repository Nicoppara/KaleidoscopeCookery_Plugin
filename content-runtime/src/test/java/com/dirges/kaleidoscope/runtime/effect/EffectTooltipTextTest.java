package com.dirges.kaleidoscope.runtime.effect;

import java.util.List;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EffectTooltipTextTest {
    @Test void kitchenFoodShowsChanceOnlyWhenApplicable() {
        var effects = List.of(
                new EffectTooltipText.Effect("kaleidoscopecookery:vigor", 600, 1, false, List.of(), .33),
                new EffectTooltipText.Effect("minecraft:night_vision", 400, 0, false, List.of(), 1));
        var lines = EffectTooltipText.effects(effects);
        var first = GsonComponentSerializer.gson().serialize(lines.getFirst());
        assertTrue(first.contains("33%"));
        assertTrue(first.contains("potion.potency.1"));
        assertTrue(first.contains("0:30"));
        var second = GsonComponentSerializer.gson().serialize(lines.getLast());
        assertTrue(second.contains("0:20"));
        assertFalse(second.contains("%"));
    }

    @Test void recipeLoreKeepsLocalizedDurationAndProvidesFallbackForMissingPackKeys() {
        var effect = new EffectTooltipText.Effect("kaleidoscopecookery:vigor", 600, 0, false, List.of());
        var line = EffectTooltipText.effects(List.of(effect)).getFirst();
        var json = GsonComponentSerializer.gson().serializeToTree(line).getAsJsonObject();
        assertEquals("potion.withDuration", json.get("translate").getAsString());
        var name = json.getAsJsonArray("with").get(0).getAsJsonObject();
        assertEquals("effect.kaleidoscopecookery.vigor", name.get("translate").getAsString());
        assertEquals("活力", name.get("fallback").getAsString());
        assertTrue(json.toString().contains("0:30"));
    }

    @Test void drinkAndSkewerNamesUsePackTranslationsAndVanillaNamesAreUntouched() {
        assertEquals("微醺", ((TranslatableComponent) EffectTooltipText.name("kaleidoscope_tavern:slightly_tipsy")).fallback());
        assertEquals("麻了", ((TranslatableComponent) EffectTooltipText.name("kaleidoscope_grilling:numb")).fallback());
        assertNull(((TranslatableComponent) EffectTooltipText.name("minecraft:speed")).fallback());
    }
}
