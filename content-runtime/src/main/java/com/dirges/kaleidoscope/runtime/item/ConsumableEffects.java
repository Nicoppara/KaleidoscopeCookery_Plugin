package com.dirges.kaleidoscope.runtime.item;

import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bukkit.item.DataComponentTypes;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import java.util.LinkedHashSet;
import java.util.List;

public final class ConsumableEffects {
    private static final Object CONSUMABLE = DataComponentTypes.byId(Key.of("minecraft:consumable"));
    private ConsumableEffects() {}

    public static List<Effect> withNative(Item item, List<Effect> configured) {
        if (CONSUMABLE == null || !(item.getComponentAsJson(CONSUMABLE) instanceof JsonObject food)
                || !food.has("on_consume_effects")) return configured;
        var result = new LinkedHashSet<>(configured);
        for (var entry : food.getAsJsonArray("on_consume_effects")) {
            var action = entry.getAsJsonObject();
            if (!action.has("type") || !action.get("type").getAsString().equals("minecraft:apply_effects")) continue;
            double chance = action.has("probability") ? action.get("probability").getAsDouble() : 1;
            for (var value : action.getAsJsonArray("effects")) {
                var effect = value.getAsJsonObject();
                result.add(new Effect(effect.get("id").getAsString(),
                        effect.has("duration") ? effect.get("duration").getAsInt() : 1,
                        effect.has("amplifier") ? effect.get("amplifier").getAsInt() : 0, chance));
            }
        }
        return List.copyOf(result);
    }
}
