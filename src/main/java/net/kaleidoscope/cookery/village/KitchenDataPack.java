package net.kaleidoscope.cookery.village;

import com.google.gson.*;

import net.kaleidoscope.cookery.nms.NmsBridgeProvider;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;

import org.bukkit.Bukkit;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minecraft reads enchantments and village pools before plugins enable. Stage the pack for its next
 * registry load.
 */
public final class KitchenDataPack {
    private static final List<String> TYPES =
            List.of("plains", "desert", "savanna", "snowy", "taiga");

    private KitchenDataPack() {}

    public static void install(KaleidoscopeCookeryPlugin plugin) {
        if (Bukkit.getWorlds().isEmpty()) return;
        Path dir = NmsBridgeProvider.bridge().dataPacksDirectory();
        Path destination = dir.resolve("kaleidoscopecookery-kitchens");
        try {
            Class<?> minecraft = Class.forName("net.minecraft.server.MinecraftServer");
            Map<String, byte[]> content = new LinkedHashMap<>();
            JsonObject version = json(minecraft, "/version.json").getAsJsonObject("pack_version");
            int format =
                    version.has("data_major")
                            ? version.get("data_major").getAsInt()
                            : version.get("data").getAsInt();
            int minor = version.has("data_minor") ? version.get("data_minor").getAsInt() : 0;
            JsonObject pack = new JsonObject(), metadata = new JsonObject();
            pack.addProperty(
                    "description", "Kaleidoscope Cookery village kitchens and tool enchantments");
            pack.addProperty("pack_format", format);
            if (format >= 82) {
                JsonArray range = new JsonArray();
                range.add(format);
                range.add(minor);
                pack.add("min_format", range);
                pack.add("max_format", range);
            }
            metadata.add("pack", pack);
            put(content, "pack.mcmeta", metadata);
            for (String type : TYPES) {
                String poolPath =
                        "data/minecraft/worldgen/template_pool/village/" + type + "/houses.json";
                JsonObject pool;
                try (InputStream in =
                        NmsBridgeProvider.bridge()
                                .villagePool(
                                        "worldgen/template_pool/village/"
                                                + type
                                                + "/houses.json")) {
                    pool =
                            in == null
                                    ? json(minecraft, "/" + poolPath)
                                    : JsonParser.parseReader(
                                                    new InputStreamReader(
                                                            in, StandardCharsets.UTF_8))
                                            .getAsJsonObject();
                }
                JsonObject extra = new JsonObject(), element = new JsonObject();
                element.addProperty("element_type", "minecraft:legacy_single_pool_element");
                element.addProperty(
                        "location", "kaleidoscopecookery:village/houses/" + type + "_kitchen");
                element.addProperty("processors", "minecraft:empty");
                element.addProperty("projection", "rigid");
                extra.addProperty("weight", 4);
                extra.add("element", element);
                var elements = pool.getAsJsonArray("elements");
                boolean present = false;
                for (JsonElement entry : elements) {
                    var existing = entry.getAsJsonObject().getAsJsonObject("element");
                    if (element.get("location").equals(existing.get("location"))) {
                        present = true;
                        break;
                    }
                }
                if (!present) elements.add(extra);
                put(content, poolPath, pool);
                String name = type + "_kitchen.nbt";
                try (InputStream in = plugin.getResource("village/" + name)) {
                    if (in == null) throw new FileNotFoundException(name);
                    put(
                            content,
                            "data/kaleidoscopecookery/structure/village/houses/" + name,
                            in.readAllBytes());
                }
            }
            enchant(content, minecraft, "quick_knife", "Quick Knife", 2, "#minecraft:swords");
            enchant(content, minecraft, "sweep", "Sweeping Harvest", 3, "minecraft:iron_hoe");
            if (installFiles(destination, content)) {
                plugin.getLogger()
                        .info(
                                "Installed the Cookery data pack. Minecraft loads new village pools"
                                        + " and enchantments on the next server start.");
            }
        } catch (IOException | ClassNotFoundException | RuntimeException | LinkageError e) {
            plugin.getLogger()
                    .log(
                            java.util.logging.Level.SEVERE,
                            "Could not install the Cookery data pack in " + dir,
                            e);
        }
    }

    private static void enchant(
            Map<String, byte[]> content,
            Class<?> minecraft,
            String id,
            String fallback,
            int max,
            String allowed)
            throws IOException {
        JsonObject definition = json(minecraft, "/data/minecraft/enchantment/efficiency.json");
        definition.remove("primary_items");
        definition.remove("exclusive_set");
        definition.addProperty("supported_items", allowed);
        definition.addProperty("max_level", max);
        JsonObject description = new JsonObject();
        description.addProperty("translate", "enchantment.kaleidoscopecookery." + id);
        description.addProperty("fallback", fallback);
        definition.add("description", description);
        definition.add("effects", new JsonObject());
        put(content, "data/kaleidoscopecookery/enchantment/" + id + ".json", definition);
    }

    private static JsonObject json(Class<?> owner, String path) throws IOException {
        try (InputStream in = owner.getResourceAsStream(path)) {
            if (in == null) throw new FileNotFoundException(path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
    }

    private static void put(Map<String, byte[]> files, String name, JsonObject object) {
        files.put(name, object.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void put(Map<String, byte[]> files, String name, byte[] content) {
        files.put(name, content);
    }

    private static boolean installFiles(Path destination, Map<String, byte[]> content)
            throws IOException {
        boolean changed = false;
        // Directory packs allow file replacement on Windows while the resource manager is running.
        // Publish the metadata last so a newly installed pack is discovered only after its data is
        // present.
        byte[] metadata = content.remove("pack.mcmeta");
        content.put("pack.mcmeta", metadata);
        for (var entry : content.entrySet()) {
            Path file = destination.resolve(entry.getKey());
            if (Files.isRegularFile(file)
                    && java.util.Arrays.equals(Files.readAllBytes(file), entry.getValue()))
                continue;
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), ".cookery-", ".tmp");
            try {
                Files.write(temp, entry.getValue());
                Files.move(
                        temp,
                        file,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
                changed = true;
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        return changed;
    }
}
