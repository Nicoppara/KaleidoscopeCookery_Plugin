package net.kaleidoscope.lib.api.gui;

import java.util.*;

/** Stable semantic role names; physical slots are editable in the generated layout YAML. */
public record MenuSchema(String id, String title, int rows, Map<String, List<Integer>> slots) {
    public MenuSchema {
        if (id == null || !id.matches("[a-z0-9_-]+:[a-z0-9_/-]+") || rows < 1 || rows > 6)
            throw new IllegalArgumentException("Invalid menu ID or rows");
        Objects.requireNonNull(title);
        Map<String, List<Integer>> copy = new LinkedHashMap<>(); Set<Integer> used = new HashSet<>();
        slots.forEach((name, positions) -> {
            if (!name.matches("[a-z][a-z0-9_-]*")) throw new IllegalArgumentException("Invalid menu role: " + name);
            for (int slot : positions) if (slot < 0 || slot >= rows * 9 || !used.add(slot))
                throw new IllegalArgumentException("Duplicate or out-of-range menu slot: " + slot);
            copy.put(name, List.copyOf(positions));
        });
        slots = Collections.unmodifiableMap(copy);
    }
}
