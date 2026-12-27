package com.dirges.kaleidoscope.tavern.mixology;

import com.google.gson.*;
import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.CustomModelData;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

/** A poured signature stores the merged outcome, so later CE reloads cannot change an existing drink. */
public final class CocktailData {
    private static final NamespacedKey EFFECTS = new NamespacedKey("kaleidoscope_tavern", "cocktail_effects");
    private static final NamespacedKey MULTIPLIER = new NamespacedKey("kaleidoscope_tavern", "signature_duration_multiplier");
    private CocktailData() { }

    static void rememberMultiplier(ItemStack drink, double value) {
        if (signature(drink)) drink.editMeta(meta -> meta.getPersistentDataContainer().set(MULTIPLIER, PersistentDataType.DOUBLE, value));
    }
    public static boolean signature(ItemStack item) { return signature(Items.id(item)); }
    public static boolean signature(String id) { return id.equals("kaleidoscope_tavern:signature_cocktail"); }
    public static ItemStack pour(KaleidoscopeTavernPlugin plugin, ItemStack result, List<ItemStack> ingredients) {
        ItemStack drink = result.asOne();
        if (!signature(drink)) return drink;
        List<Effect> effects = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        Set<String> potionIds = new HashSet<>();
        for (ItemStack ingredient : ingredients) {
            if (ingredient.getItemMeta() instanceof PotionMeta potion) {
                colors.add(0xffffff);
                for (var effect : com.dirges.kaleidoscope.runtime.util.PotionData.effects(potion)) {
                    String id = effect.getType().getKey().toString();
                    potionIds.add(id);
                    effects.add(new Effect(id, Math.max(1, effect.getDuration() / 20 * 20), effect.getAmplifier(), 1));
                }
                continue;
            }
            var definition = plugin.cocktailIngredients().get(Items.id(ingredient));
            if (definition != null && definition.color() >= 0) colors.add(definition.color());
            int quality = DrinkData.quality(ingredient);
            if (quality > 0) effects.addAll(plugin.effectProfiles().effects(Items.id(ingredient), quality));
        }
        double multiplier = drink.getPersistentDataContainer().getOrDefault(MULTIPLIER, PersistentDataType.DOUBLE, 1.2);
        List<Effect> merged = MixologyRules.merge(effects, multiplier, potionIds, plugin.potionBalance());
        String snapshot = encode(merged);
        drink.editMeta(meta -> {
            meta.getPersistentDataContainer().remove(MULTIPLIER);
            meta.getPersistentDataContainer().set(EFFECTS, PersistentDataType.STRING, snapshot);
        });
        var previous=com.dirges.kaleidoscope.runtime.item.component.Components.get(drink,DataComponentTypes.CUSTOM_MODEL_DATA);var model=CustomModelData.customModelData().addColors(List.of(Color.fromRGB(MixologyRules.mixColors(colors))));
        if(previous!=null){model.addFloats(previous.floats()).addFlags(previous.flags()).addStrings(previous.strings());if(previous.colors().size()>1)model.addColors(previous.colors().subList(1,previous.colors().size()));}
        com.dirges.kaleidoscope.runtime.item.component.Components.set(drink,DataComponentTypes.CUSTOM_MODEL_DATA,model.build());
        return drink;
    }
    public static List<Effect> effects(KaleidoscopeTavernPlugin plugin, ItemStack item) {
        String raw = item.getPersistentDataContainer().get(EFFECTS, PersistentDataType.STRING);
        return raw==null?List.of():decode(raw);
    }
    public static String encode(List<Effect> effects) {
        if (effects.size() > 128) throw new IllegalArgumentException("Too many cocktail effects");
        JsonArray array = new JsonArray();
        for (Effect effect : effects) {
            validate(effect);
            JsonObject entry = new JsonObject();
            entry.addProperty("id", effect.id()); entry.addProperty("ticks", effect.ticks());
            entry.addProperty("amplifier", effect.amplifier()); entry.addProperty("probability", effect.probability());
            array.add(entry);
        }
        return array.toString();
    }
    public static List<Effect> decode(String raw) {
        if (raw.length() > 65536) throw new IllegalArgumentException("Cocktail effects are too large");
        JsonArray array = JsonParser.parseString(raw).getAsJsonArray();
        if (array.size() > 128) throw new IllegalArgumentException("Too many cocktail effects");
        List<Effect> effects = new ArrayList<>();
        for (var value : array) {
            var entry = value.getAsJsonObject();
            Effect effect = new Effect(entry.get("id").getAsString(), entry.get("ticks").getAsInt(),
                    entry.get("amplifier").getAsInt(), entry.get("probability").getAsDouble());
            validate(effect); effects.add(effect);
        }
        return List.copyOf(effects);
    }
    private static void validate(Effect effect) {
        if (NamespacedKey.fromString(effect.id()) == null || effect.ticks() < 1 || effect.ticks() > com.dirges.kaleidoscope.runtime.effect.EffectClock.MAX_TICKS
                || effect.amplifier() < 0 || effect.amplifier() > 255 || !Double.isFinite(effect.probability())
                || effect.probability() < 0 || effect.probability() > 1) throw new IllegalArgumentException("Invalid cocktail effect");
    }
}
