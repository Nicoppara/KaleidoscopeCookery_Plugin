package com.dirges.kaleidoscope.cookery.menus;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KitchenHomeLayoutTest {
    @TempDir Path directory;

    @Test void upgradesLegacyHomeWithoutAddonModules() throws Exception {
        Path file = Files.createDirectories(directory.resolve("ui/menus")).resolve("home.yml");
        Files.writeString(file, """
                title: My kitchen
                rows: 3
                roles:
                  appliances: [10,11,12,13,14,15,16]
                  soup: [21]
                  groups: [23]
                """);
        var schema = KitchenHomeLayout.prepare(directory, "default");
        var upgraded = YamlConfiguration.loadConfiguration(file.toFile());
        assertEquals("My kitchen", upgraded.getString("title"));
        schema.slots().forEach((role, slots) -> assertEquals(slots, upgraded.getIntegerList("roles." + role)));
        String saved = Files.readString(file);
        KitchenHomeLayout.prepare(directory, "default");
        assertEquals(saved, Files.readString(file));
    }

    @Test void preservesAssignedSlotsAndHandlesCollisions() throws Exception {
        Path file = Files.createDirectories(directory.resolve("ui/menus")).resolve("home.yml");
        Files.writeString(file, """
                title: Custom
                rows: 3
                roles:
                  appliances: [1,2,3,4,5,6,7]
                  soup: [19]
                  groups: [23]
                  end: [20]
                """);
        KitchenHomeLayout.prepare(directory, "default");
        var layout = YamlConfiguration.loadConfiguration(file.toFile());
        assertEquals(List.of(19), layout.getIntegerList("roles.soup"));
        assertEquals(List.of(20), layout.getIntegerList("roles.end"));
        assertEquals(List.of(), layout.getList("roles.chinesefood"));
        assertEquals(List.of(), layout.getList("roles.nether"));
        assertEquals(List.of(25), layout.getIntegerList("roles.worldliquor"));
    }
}
