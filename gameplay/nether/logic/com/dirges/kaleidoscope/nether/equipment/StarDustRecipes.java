package com.dirges.kaleidoscope.nether.equipment;

import java.util.*;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.recipe.IngredientSelectors;
import com.dirges.kaleidoscope.runtime.recipe.ItemRecipeCatalog;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public final class StarDustRecipes extends ItemRecipeCatalog<StarDustRecipes.Source, StarDustRecipes.Index> {
    public record Upgrade(Set<String> inputs, String result, int count) { }
    record Source(List<String> selectors, List<String> fallback, String result, int count) { }
    record Index(Map<Key, Upgrade> recipes, Map<String, Upgrade> byInput) { }

    public StarDustRecipes(AddonPlugin plugin) {
        super(plugin, "kaleidoscope_nether:star_dust", "nether star dust recipes", new Index(Map.of(), Map.of()));
    }

    @Override
    protected Source read(Key id, ConfigSection section) {
        var selectors = section.getStringList("ingredients");
        if (selectors.isEmpty()) throw new IllegalArgumentException("Star-dust upgrade has no ingredients");
        var fallback = section.getStringList("missing-tag-fallback");
        if (!fallback.isEmpty() && (selectors.size() != 1 || !selectors.getFirst().startsWith("#"))) {
            throw new IllegalArgumentException("Star-dust fallback requires exactly one tag selector");
        }
        int count = section.getInt("count", 1);
        if (count < 1 || count > 64) throw new IllegalArgumentException("Invalid star-dust output count");
        return new Source(List.copyOf(selectors), List.copyOf(fallback), section.getNonNullIdentifier("result").asString(), count);
    }

    @Override
    protected Index compile(Map<Key, Source> source, IngredientSelectors selectors) {
        Map<Key, Upgrade> recipes = new LinkedHashMap<>();
        Map<String, Upgrade> byInput = new HashMap<>();
        for (var entry : source.entrySet()) {
            Source recipe = entry.getValue();
            Set<String> inputs = new LinkedHashSet<>();
            for (String selector : recipe.selectors()) {
                if (!selector.startsWith("#")) {
                    inputs.add(Key.of(selector).asString());
                } else if (recipe.fallback().isEmpty()) {
                    inputs.addAll(selectors.tag(selector.substring(1)));
                } else {
                    var tag = selectors.tag(selector.substring(1));
                    inputs.addAll(tag);
                    if (tag.isEmpty()) for (String item : recipe.fallback()) inputs.add(Key.of(item).asString());
                }
            }
            Upgrade upgrade = new Upgrade(Set.copyOf(inputs), recipe.result(), recipe.count());
            for (String item : inputs) {
                if (byInput.putIfAbsent(item, upgrade) != null) {
                    throw new IllegalArgumentException("Overlapping star-dust input " + item + " in " + entry.getKey());
                }
            }
            recipes.put(entry.getKey(), upgrade);
        }
        return new Index(Collections.unmodifiableMap(recipes), Map.copyOf(byInput));
    }

    public Upgrade find(String input) { return input == null ? null : index().byInput().get(input); }
    public Map<Key, Upgrade> recipes() { return index().recipes(); }
}
