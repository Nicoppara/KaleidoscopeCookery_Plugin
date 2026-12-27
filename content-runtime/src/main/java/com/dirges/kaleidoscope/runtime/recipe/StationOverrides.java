package com.dirges.kaleidoscope.runtime.recipe;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Keep CE definitions intact. Each edit references the exact snapshot shown to its author. */
public final class StationOverrides {
    private final Path file;
    private final Properties results = new Properties();
    private volatile List<StationRecipe> defaults = List.of();
    private volatile List<StationRecipe> current = List.of();

    private final Set<String> stations;

    StationOverrides(Path directory, Set<String> stations) throws IOException {
        this.stations = Set.copyOf(stations);
        file = directory.resolve("recipe-results.properties");
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                results.load(reader);
            }
        }
    }

    public boolean supported(StationRecipe recipe) {
        return recipe.count() == 1 && stations.contains(recipe.station());
    }

    public List<StationRecipe> all() { return current; }

    public List<String> choices(StationRecipe recipe) {
        return defaults.stream().filter(this::supported)
                .filter(r -> r.station().equals(recipe.station()) && r.carrier().equals(recipe.carrier())
                        && r.remainder().equals(recipe.remainder()))
                .map(StationRecipe::result).distinct().sorted().toList();
    }

    synchronized void publish(List<StationRecipe> definitions) {
        defaults = List.copyOf(definitions);
        current = defaults.stream().map(r -> {
            String output = results.getProperty(r.id());
            if (output == null || !supported(r) || !choices(r).contains(output)) return r;
            return new StationRecipe(r.id(), r.station(), r.ingredients(), output, r.count(), r.ticks(), r.carrier(), r.remainder());
        }).toList();
    }

    public synchronized void save(List<StationRecipe> snapshot, StationRecipe recipe, String output) throws IOException {
        if (snapshot != current || !snapshot.contains(recipe)) throw new IllegalStateException("Recipe list changed");
        if (!supported(recipe) || (output != null && !choices(recipe).contains(output)))
            throw new IllegalArgumentException("Unsupported result");
        var next = new Properties();
        next.putAll(results);
        if (output == null) next.remove(recipe.id());
        else next.setProperty(recipe.id(), output);
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "recipe-results-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                next.store(writer, "Kaleidoscope recipe result overrides");
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        results.clear();
        results.putAll(next);
        publish(defaults);
    }
}
