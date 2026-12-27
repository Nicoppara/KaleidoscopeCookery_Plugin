package com.dirges.kaleidoscope.cookery.menus;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.kaleidoscope.lib.api.gui.MenuSchema;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

final class KitchenHomeLayout {
    private static final List<String> ADDONS = List.of("chinesefood", "nether", "end", "worldliquor");

    static MenuSchema prepare(Path directory, String title) {
        var schema = new MenuSchema("cookery:home", title, 3,
                Map.of("appliances", List.of(10,11,12,13,14,15,16), "soup", List.of(21), "groups", List.of(23),
                        "chinesefood", List.of(19), "nether", List.of(20), "end", List.of(24), "worldliquor", List.of(25)));
        Path path = directory.resolve("ui/menus/home.yml");
        if (Files.notExists(path)) return schema;
        try {
            var yaml = new YamlConfiguration();
            yaml.load(path.toFile());
            var roles = yaml.getConfigurationSection("roles");
            if (roles == null || roles.getKeys(false).containsAll(ADDONS)) return schema;
            Map<String, List<Integer>> slots = new LinkedHashMap<>();
            for (String role : roles.getKeys(false)) {
                // Leave invalid layouts to the normal GUI validator.
                if (!schema.slots().containsKey(role) || !roles.isList(role)) return schema;
                slots.put(role, roles.getIntegerList(role));
            }
            if (!slots.keySet().containsAll(List.of("appliances", "soup", "groups"))) return schema;
            int rows = yaml.getInt("rows");
            new MenuSchema(schema.id(), title, rows, slots);
            Set<Integer> used = new HashSet<>();
            slots.values().forEach(used::addAll);
            for (String role : ADDONS) {
                if (slots.containsKey(role)) continue;
                int slot = schema.slots().get(role).getFirst();
                // An occupied or out-of-range slot hides only that optional shortcut.
                roles.set(role, slot < rows * 9 && used.add(slot) ? List.of(slot) : List.of());
            }
            Path tmp = Files.createTempFile(path.getParent(), "home-", ".tmp");
            try {
                yaml.save(tmp.toFile());
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
            return schema;
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalArgumentException("Cannot upgrade kitchen menu " + path, e);
        }
    }
}
