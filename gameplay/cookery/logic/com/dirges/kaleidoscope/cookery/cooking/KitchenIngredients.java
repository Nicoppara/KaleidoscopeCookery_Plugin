package com.dirges.kaleidoscope.cookery.cooking;

import com.dirges.kaleidoscope.cookery.kitchen.ItemTags;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;

/** A parser-local view. No registry or tag queries run while a pot is ticking. */
final class KitchenIngredients {
    private static final Key AIR = Key.of("minecraft:air");
    private final Map<String, List<Key>> parsed = new HashMap<>();
    private final Map<Key, List<Key>> expanded = new HashMap<>();
    private final Function<Key, Collection<Key>> lookup;
    private final Predicate<Key> present;

    KitchenIngredients(Function<Key, Collection<Key>> lookup, Predicate<Key> present) {
        this.lookup = lookup;
        this.present = present;
    }

    static KitchenIngredients current() {
        return new KitchenIngredients(tag -> {
            Set<Key> values = new TreeSet<>(Comparator.comparing(Key::asString));
            collect(tag, values, new HashSet<>(), 0);
            return values;
        }, key -> Item.byId(key) != null);
    }

    private static void collect(Key tag, Set<Key> values, Set<Key> path, int depth) {
        if (depth > 8 || !path.add(tag)) return;
        for (var id : CraftEngine.instance().itemManager().itemIdsByTag(tag)) values.add(id.key());
        for (String raw : ItemTags.instance().members(tag)) {
            if (raw.startsWith("#")) collect(Key.of(raw.substring(1)), values, path, depth + 1);
            else values.add(Key.of(raw.startsWith("craftengine:") ? raw.substring(12) : raw));
        }
        path.remove(tag);
    }

    List<Key> choices(String selector) {
        return parsed.computeIfAbsent(selector, this::expand);
    }

    private List<Key> expand(String selector) {
        Set<Key> values = new LinkedHashSet<>();
        for (String raw : selector.split("\\|", -1)) {
            String value = raw.trim();
            if (value.isEmpty() || value.equals("#")) throw new IllegalArgumentException("Empty kitchen ingredient in " + selector);
            if (value.startsWith("#")) {
                Key tag = Key.of(value.substring(1));
                values.addAll(expanded.computeIfAbsent(tag, key -> List.copyOf(lookup.apply(key))));
            } else {
                values.add(Key.of(value));
            }
        }
        values.removeIf(key -> key.equals(AIR) || !present.test(key));
        return List.copyOf(values);
    }
}
