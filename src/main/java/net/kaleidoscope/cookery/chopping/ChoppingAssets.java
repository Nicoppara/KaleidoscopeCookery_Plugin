package net.kaleidoscope.cookery.chopping;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializer;

import net.kaleidoscope.cookery.config.CookeryYaml;
import net.momirealms.craftengine.bukkit.api.event.AsyncResourcePackCacheEvent;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ChoppingAssets implements Listener {
    public static final Key BOARD = Key.of("kaleidoscopecookery:chopping_board");
    public static final Key KNIFE = Key.of("kaleidoscopecookery:iron_kitchen_knife");
    private static final Key PUMPKIN = Key.minecraft("pumpkin");
    private static final Key PAPER = Key.minecraft("paper");
    static final String PIECE_MODEL = "kaleidoscopecookery:chop/piece";
    private static final String ASSETS = "assets/kaleidoscopecookery/";
    private static final LocalDateTime ZIP_TIME = LocalDateTime.of(2000, 1, 1, 0, 0);
    // ZIP 时间戳与 JSON 键顺序固定，配置不变时保留资源包摘要
    private static final Gson GSON = new GsonBuilder()
            .registerTypeHierarchyAdapter(Map.class, (JsonSerializer<Map<String, ?>>) (fields, type, context) -> {
                var object = new JsonObject();
                new TreeMap<>(fields).forEach((key, value) -> object.add(key, context.serialize(value)));
                return object;
            })
            .create();

    enum Slice {
        LEFT(0, 6), RIGHT(6, 16), MIDDLE(6, 10), END(10, 16);

        final int left;
        final int right;
        final float center;
        final float width;

        Slice(int left, int right) {
            this.left = left;
            this.right = right;
            center = (left + right) / 32f - .5f;
            width = (right - left) / 16f;
        }
    }

    record Food(Key texture, boolean pumpkin, int firstModel, List<Item> slices) {
        int modelNumber(Slice slice) {
            return firstModel + slice.ordinal();
        }

        // 仅供展示元数据引用，切片栈不进入玩家背包
        Item display(Slice slice) {
            return slices.get(slice.ordinal());
        }
    }

    private final Map<Key, Food> foods;
    private final Path pack;

    public ChoppingAssets(SectionNode config, Path pack) throws IOException {
        this.pack = pack;
        Map<String, Key> textures = new TreeMap<>();
        for (var entry : CookeryYaml.section(config, "ingredients").value().entrySet()) {
            Key item = CookeryYaml.key(entry.getKey().toString());
            Key texture = CookeryYaml.key(String.valueOf(entry.getValue().value()));
            textures.put(item.asString(), texture);
        }
        Map<Key, Food> entries = new LinkedHashMap<>();
        int firstModel = 1;
        int slicesPerFood = Slice.values().length;
        for (var entry : textures.entrySet()) {
            Key item = Key.of(entry.getKey());
            List<Item> slices = new ArrayList<>(slicesPerFood);
            for (int index = 0; index < slicesPerFood; index++) {
                slices.add(Item.byId(PAPER).itemModel(PIECE_MODEL).customModelData(firstModel + index));
            }
            entries.put(item, new Food(entry.getValue(), item.equals(PUMPKIN), firstModel, List.copyOf(slices)));
            firstModel += slicesPerFood;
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

    @EventHandler
    public void contributePack(AsyncResourcePackCacheEvent event) {
        event.registerExternalResourcePack(pack);
    }

    static float seam(int cuts) {
        return (cuts == 1 ? Slice.LEFT.right : Slice.MIDDLE.right) / 16f - .5f;
    }

    private static byte[] build(Map<Key, Food> foods) throws IOException {
        var data = new ByteArrayOutputStream();
        List<Object> sources = new ArrayList<>();
        List<Object> models = new ArrayList<>();
        Slice[] slices = Slice.values();
        try (var zip = new ZipOutputStream(data)) {
            for (Food food : foods.values()) {
                List<Object> regions = new ArrayList<>(slices.length);
                for (Slice slice : slices) {
                    int number = food.modelNumber(slice);
                    String path = "chop/" + number;
                    String name = "kaleidoscopecookery:" + path;
                    Object model = food.pumpkin()
                            ? pumpkin(food.texture(), slice.left, slice.right)
                            : Map.of("parent", "minecraft:item/generated", "textures", Map.of("layer0", name));
                    write(zip, ASSETS + "models/" + path + ".json", model);
                    models.add(Map.of("threshold", number, "model", Map.of("type", "minecraft:model", "model", name)));
                    if (!food.pumpkin()) {
                        regions.add(Map.of("sprite", name, "x", slice.left, "y", 0,
                                "width", slice.right - slice.left, "height", 16));
                    }
                }
                if (!regions.isEmpty()) {
                    sources.add(Map.of("type", "minecraft:unstitch", "resource", food.texture().asString(),
                            "divisor_x", 16, "divisor_y", 16, "regions", regions));
                }
            }
            if (!models.isEmpty()) {
                write(zip, ASSETS + "items/chop/piece.json", Map.of("model", Map.of(
                        "type", "minecraft:range_dispatch", "property", "minecraft:custom_model_data",
                        "fallback", Map.of("type", "minecraft:empty"), "entries", models)));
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
        entry.setTimeLocal(ZIP_TIME);
        zip.putNextEntry(entry);
        zip.write(GSON.toJson(value).getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
