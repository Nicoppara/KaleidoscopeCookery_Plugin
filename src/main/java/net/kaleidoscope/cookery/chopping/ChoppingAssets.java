package net.kaleidoscope.cookery.chopping;

import com.google.gson.Gson;
import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.momirealms.craftengine.bukkit.api.event.AsyncResourcePackCacheEvent;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ChoppingAssets implements Listener {
    public static final Key BOARD = Key.of("kaleidoscopecookery:chopping_board");
    public static final Key KNIFE = Key.of("kaleidoscopecookery:iron_kitchen_knife");
    private static final Key PUMPKIN = Key.minecraft("pumpkin");
    private static final int[] EDGES = {0, 6, 16};
    private static final Gson GSON = new Gson();

    record Food(String path, Key texture, boolean pumpkin) {
        String modelId(int piece) {
            return "kaleidoscopecookery:chopping/" + path + "/" + piece;
        }
    }

    private final Map<Key, Food> foods;
    private final Path pack;

    public ChoppingAssets(SectionNode config, Path pack) throws IOException {
        this.pack = pack;
        Map<Key, Food> entries = new TreeMap<>((a, b) -> a.asString().compareTo(b.asString()));
        for (var entry : CookingRecipe.section(config, "ingredients").value().entrySet()) {
            Key item = CookingRecipe.key(entry.getKey().toString());
            Key texture = CookingRecipe.key(String.valueOf(entry.getValue().value()));
            entries.put(item, new Food(item.namespace() + "/" + item.value(), texture, item.equals(PUMPKIN)));
        }
        foods = Map.copyOf(entries);
        byte[] bytes = build(entries);
        if (!Files.exists(pack) || !java.util.Arrays.equals(bytes, Files.readAllBytes(pack))) {
            Files.write(pack, bytes);
        }
    }

    Food food(Key item) {
        return foods.get(item);
    }

    public List<Key> sampleItems() {
        return foods.keySet().stream().sorted((a, b) -> a.asString().compareTo(b.asString())).toList();
    }

    @EventHandler
    public void contributePack(AsyncResourcePackCacheEvent event) {
        event.registerExternalResourcePack(pack);
    }

    static float seam() {
        return EDGES[1] / 16f - .5f;
    }

    static float center(int i) {
        return (EDGES[i] + EDGES[i + 1]) / 32f - .5f;
    }

    private static byte[] build(Map<Key, Food> foods) throws IOException {
        var data = new ByteArrayOutputStream();
        List<Object> sources = new ArrayList<>();
        try (var zip = new ZipOutputStream(data)) {
            for (Food food : foods.values()) {
                List<Object> regions = new ArrayList<>(EDGES.length - 1);
                for (int piece = 0; piece < EDGES.length - 1; piece++) {
                    int left = EDGES[piece], right = EDGES[piece + 1];
                    String name = food.modelId(piece);
                    String path = name.substring(name.indexOf(':') + 1);
                    Object model = food.pumpkin
                            ? pumpkin(food.texture, left, right)
                            : Map.of("parent", "minecraft:item/generated", "textures", Map.of("layer0", name));
                    write(zip, "assets/kaleidoscopecookery/models/" + path + ".json", model);
                    // 裁出的图块会铺满生成模型，沿 X 缩回原图中的宽度
                    Object definition = food.pumpkin
                            ? Map.of("type", "minecraft:model", "model", name)
                            : Map.of("type", "minecraft:model", "model", name, "transformation",
                            Map.of("scale", List.of((right - left) / 16.0, 1, 1),
                                   "translation", List.of(0, 0, 0),
                                   "left_rotation", List.of(0, 0, 0, 1),
                                   "right_rotation", List.of(0, 0, 0, 1)));
                    write(zip, "assets/kaleidoscopecookery/items/" + path + ".json", Map.of("model", definition));
                    if (!food.pumpkin) {
                        regions.add(Map.of("sprite", name, "x", left, "y", 0, "width", right - left, "height", 16));
                    }
                }
                if (!regions.isEmpty()) {
                    sources.add(Map.of("type", "minecraft:unstitch", "resource", food.texture.asString(),
                            "divisor_x", 16, "divisor_y", 16, "regions", regions));
                }
            }
            write(zip, "assets/minecraft/atlases/items.json", Map.of("sources", sources));
        }
        return data.toByteArray();
    }

    private static Object pumpkin(Key skin, int left, int right) {
        var faces = Map.of(
                "down", face(left, 0, right, 16, "#top"),
                "up", face(left, 0, right, 16, "#top"),
                "north", face(16 - right, 0, 16 - left, 16, "#skin"),
                "south", face(left, 0, right, 16, "#skin"),
                "west", face(0, 0, 16, 16, left == 0 ? "#skin" : "#top"),
                "east", face(0, 0, 16, 16, right == 16 ? "#skin" : "#top"));
        return Map.of("parent", "minecraft:block/block",
                "textures", Map.of("skin", skin.asString(), "top", "minecraft:block/pumpkin_top", "particle", "#skin"),
                "elements", List.of(Map.of("from", List.of(left, 0, 0), "to", List.of(right, 16, 16), "faces", faces)));
    }

    private static Object face(int u0, int v0, int u1, int v1, String texture) {
        return Map.of("uv", List.of(u0, v0, u1, v1), "texture", texture);
    }

    private static void write(ZipOutputStream zip, String file, Object value) throws IOException {
        var entry = new ZipEntry(file);
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(GSON.toJson(value).getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
