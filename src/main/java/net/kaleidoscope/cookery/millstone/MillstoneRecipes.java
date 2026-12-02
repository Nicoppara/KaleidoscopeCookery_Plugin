package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.config.CookeryYaml;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import java.util.HashMap;
import java.util.Map;

public final class MillstoneRecipes {
    private final Map<Key, Recipe> recipes;

    private MillstoneRecipes(Map<Key, Recipe> recipes) {
        this.recipes = Map.copyOf(recipes);
    }

    public static MillstoneRecipes load(SectionNode config) {
        var result = new HashMap<Key, Recipe>();
        CookeryYaml.section(config, "recipes").value().forEach((name, node) -> {
            if (!(node instanceof SectionNode section)) {
                throw new IllegalArgumentException("Invalid millstone recipe " + name);
            }
            Key input = CookeryYaml.key(section.getStringOrDefault("", Route.from("input")));
            Key output = CookeryYaml.key(section.getStringOrDefault("", Route.from("result")));
            int count = CookeryYaml.integer(section, "count", 1, 64);
            int turns = CookeryYaml.integer(section, "turns", 1, 16);
            if (result.putIfAbsent(input, new Recipe(output, count, turns * MillstoneTrack.STEPS)) != null) {
                throw new IllegalArgumentException("Duplicate millstone input " + input);
            }
        });
        return new MillstoneRecipes(result);
    }

    Recipe find(Item item) {
        return item.isEmpty() ? null : recipes.get(item.id());
    }

    record Recipe(Key output, int count, int steps) {}
}
