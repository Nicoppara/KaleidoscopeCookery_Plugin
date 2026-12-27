package com.dirges.kaleidoscope.runtime.plugin;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.recipe.RecipeMenuService;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;

/** Parse pack metadata once. Resolve optional dependencies when opening a menu, after CE loads its items. */
public final class RecipePreviews {
    private RecipePreviews() {}

    private record Row(String id, String method, List<Set<String>> slots, Set<String> containers,
                       String result, int count, List<String> notes, List<Set<String>> requires) {}

    public record Conversion(String id, String method, String input, String output, List<String> notes) {}

    public static List<RecipeMenuService.Entry> load(ModuleContext context) {
        return catalog(context, List.of()).get();
    }

    public static Supplier<List<RecipeMenuService.Entry>> catalog(ModuleContext context, List<Conversion> conversions) {
        List<Row> rows = new ArrayList<>();
        try (var stream = context.resource("recipe-previews.json")) {
            if (stream != null) Collections.addAll(rows, new Gson().fromJson(
                    new InputStreamReader(stream, StandardCharsets.UTF_8), Row[].class));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load recipes for " + context.id(), e);
        }
        for (var recipe : conversions) {
            var input = Set.of(recipe.input);
            rows.add(new Row(recipe.id, recipe.method, List.of(input), Set.of(), recipe.output, 1, recipe.notes,
                    List.of(input, Set.of(recipe.output))));
        }
        var entries = rows.stream().map(row -> AddonPlugin.previewEntry(row.id, row.method,
                row.slots, row.containers, row.result, row.count, row.notes)).toList();
        Map<String, List<Set<String>>> required = new HashMap<>();
        for (var row : rows) if (row.requires != null && !row.requires.isEmpty()) required.put(row.id, row.requires);
        if (required.isEmpty()) return () -> entries;
        return () -> {
            var available = new HashMap<String, Boolean>();
            var result = new ArrayList<RecipeMenuService.Entry>(entries.size());
            for (var entry : entries) {
                var groups = required.get(entry.id());
                if (groups == null || groups.stream().allMatch(group -> group.stream()
                        .anyMatch(id -> available.computeIfAbsent(id, RecipePreviews::present)))) result.add(entry);
            }
            return List.copyOf(result);
        };
    }

    private static boolean present(String id) {
        if (id.startsWith("#")) {
            return !CraftEngine.instance().itemManager().itemIdsByTag(Key.of(id.substring(1))).isEmpty();
        }
        return Item.byId(Key.of(id)) != null;
    }
}
