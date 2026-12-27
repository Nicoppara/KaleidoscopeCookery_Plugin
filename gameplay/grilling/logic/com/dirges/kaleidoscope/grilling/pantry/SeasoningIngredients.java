package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.runtime.plugin.ItemSectionIndex;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;

/** Source ingredient kinds and sampled default resource colors, loaded together by CE. */
public final class SeasoningIngredients extends ItemSectionIndex<String, SeasoningIngredients.Ingredient, SeasoningIngredients.Snapshot> {
    public record Ingredient(String kind, boolean base, List<Integer> colors) { public Ingredient { colors = List.copyOf(colors); } }
    record Snapshot(Map<String, Ingredient> items, Set<String> base, long revision) { }
    private final AddonPlugin plugin;
    public SeasoningIngredients(AddonPlugin plugin) {
        super("kaleidoscope_grilling:seasoning_ingredients", "grilling seasoning ingredients", new Snapshot(Map.of(), Set.of(), 0));
        this.plugin = plugin;
    }

    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        String kind = data.getString("kind", "none");
        if (!Set.of("none", "speed", "strength", "duration", "totem", "vitality", "numbness").contains(kind)) throw new IllegalArgumentException("Unknown seasoning kind: " + kind);
        List<Integer> colors = data.getList("colors", value -> value.getAsInt());
        if (colors.size() != 2 || colors.stream().anyMatch(color -> color < 0 || color > 0xffffff)) throw new IllegalArgumentException("Seasoning needs two RGB colors");
        pending.put(id.asString(), new Ingredient(kind, data.getBoolean("base", false), colors));
    }
    @Override protected Snapshot compileIndex() {
        Set<String> bases = new LinkedHashSet<>();
        pending.forEach((id, ingredient) -> { if (ingredient.base) bases.add(id); });
        if (bases.isEmpty() || bases.size() > SeasoningModifiers.CAPACITY) {
            plugin.getLogger().warning("Invalid seasoning base count. Retaining previous ingredients.");
            return null;
        }
        return new Snapshot(Map.copyOf(pending), Collections.unmodifiableSet(bases), index().revision + 1);
    }

    private static final List<Integer> DEFAULT_COLORS = List.of(0xb86b45, 0xe0a56a);
    public boolean accepts(String item) { return index().items.containsKey(item); }
    public boolean hasBase(List<String> ingredients) { return SeasoningModifiers.hasBase(ingredients, index().base); }
    public SeasoningModifiers.Counts summarize(List<String> ingredients) {
        return SeasoningModifiers.summarize(ingredients, index().items);
    }

    public long count(List<String> ingredients, String kind) {
        var items = index().items;
        int matches = 0;
        for (String id : ingredients) {
            var entry = items.get(id);
            if (entry != null && entry.kind.equals(kind)) matches++;
        }
        return matches;
    }
    public Set<String> bases() { return index().base; }
    public long revision() { return index().revision; }
    public List<Integer> colors(String ingredient) {
        var entry = index().items.get(ingredient);
        return entry == null ? DEFAULT_COLORS : entry.colors;
    }
}
