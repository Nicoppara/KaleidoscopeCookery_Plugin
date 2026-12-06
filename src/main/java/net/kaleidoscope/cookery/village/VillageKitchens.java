package net.kaleidoscope.cookery.village;

import com.google.gson.*;

import net.kaleidoscope.cookery.item.ItemKeys;
import net.kaleidoscope.cookery.item.KitchenEnchantments;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.kaleidoscope.cookery.recipe.*;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.kaleidoscope.cookery.util.RecipeUtils;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class VillageKitchens implements Listener {
    private static final NamespacedKey FIXTURE = key("kitchen_fixture"),
            LOOT = key("kitchen_loot"),
            JOB = key("chef_stove"),
            TIER = key("chef_trade_tier"),
            RESTOCK = key("chef_last_restock");
    private static final Key STOVE = Key.of("kaleidoscopecookery:stove");
    private final Map<Integer, List<JsonObject>> offers = new HashMap<>();
    private final Map<String, JsonArray> loot = new HashMap<>();
    private final Set<UUID> watching = ConcurrentHashMap.newKeySet();
    private final KaleidoscopeCookeryPlugin plugin;

    public VillageKitchens(KaleidoscopeCookeryPlugin plugin) {
        this.plugin = plugin;
        for (var row : json("chef-trades").getAsJsonArray()) {
            var obj = row.getAsJsonObject();
            offers.computeIfAbsent(obj.get("level").getAsInt(), k -> new ArrayList<>()).add(obj);
        }
        for (var id : List.of("village_chest", "village_hide_chest"))
            loot.put(id, json(id).getAsJsonObject().getAsJsonArray("pools"));
        for (World world : Bukkit.getWorlds())
            for (Chunk chunk : world.getLoadedChunks()) queue(chunk);
    }

    private JsonElement json(String filename) {
        try (var in =
                new InputStreamReader(
                        Objects.requireNonNull(plugin.getResource("village/" + filename + ".json")),
                        StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static NamespacedKey key(String s) {
        return new NamespacedKey("kaleidoscopecookery", s);
    }

    private void queue(Chunk chunk) {
        World world = chunk.getWorld();
        int x = chunk.getX(), z = chunk.getZ();
        Bukkit.getRegionScheduler()
                .runDelayed(
                        plugin,
                        world,
                        x,
                        z,
                        t -> {
                            if (!world.isChunkLoaded(x, z)) return;
                            for (var state :
                                    chunk.getTileEntities(
                                            b ->
                                                    b.getType() == Material.BARREL
                                                            || b.getType() == Material.CHEST,
                                            false)) {
                                if (state instanceof Container container) fixture(container);
                            }
                            for (var entity : chunk.getEntities())
                                if (entity instanceof Villager v) watch(v);
                        },
                        4);
    }

    @EventHandler
    public void loaded(ChunkLoadEvent e) {
        queue(e.getChunk());
    }

    @EventHandler
    public void spawned(CreatureSpawnEvent e) {
        if (e.getEntity() instanceof Villager v) watch(v);
    }

    @EventHandler
    public void entities(EntitiesLoadEvent e) {
        for (var entity : e.getEntities()) if (entity instanceof Villager v) watch(v);
    }

    private void fixture(Container marker) {
        var pdc = marker.getPersistentDataContainer();
        String lootId = pdc.get(LOOT, PersistentDataType.STRING);
        if (lootId != null && loot.containsKey(lootId)) {
            var random =
                    new Random(marker.getWorld().getSeed() ^ marker.getLocation().toBlockKey());
            var inventory = marker.getInventory();
            if (inventory.isEmpty())
                for (var element : loot.get(lootId)) {
                    var pool = element.getAsJsonObject();
                    var entries = pool.getAsJsonArray("entries");
                    int total = 0;
                    for (var entry : entries) total += weight(entry.getAsJsonObject());
                    int rolls = number(pool.get("rolls"), random);
                    for (int i = 0; i < rolls; i++) {
                        int choice = random.nextInt(total);
                        for (var value : entries) {
                            var entry = value.getAsJsonObject();
                            choice -= weight(entry);
                            if (choice >= 0) continue;
                            int count = 1;
                            if (entry.has("functions"))
                                for (var fun : entry.getAsJsonArray("functions")) {
                                    var fields = fun.getAsJsonObject();
                                    if (fields.has("count"))
                                        count = number(fields.get("count"), random);
                                }
                            String id =
                                    entry.get("name")
                                            .getAsString()
                                            .replace(
                                                    "kaleidoscope_cookery:",
                                                    "kaleidoscopecookery:");
                            ItemStack item = stack(id.replace(":rice_seed", ":rice"), count);
                            if (item != null) inventory.addItem(item);
                            break;
                        }
                    }
                }
            pdc.remove(LOOT);
            marker.update();
            return;
        }
        String id = pdc.get(FIXTURE, PersistentDataType.STRING);
        if (id == null) return;
        var definition = CraftEngineBlocks.byId(Key.of("kaleidoscopecookery:" + id));
        if (definition == null) return;
        var state = definition.defaultState();
        if (id.equals("stove") && marker.getBlockData() instanceof Directional data) {
            var facing = state.<Direction>getProperty("facing");
            if (facing != null)
                state = state.with(facing, Direction.valueOf(data.getFacing().name()));
            var lit = state.<Boolean>getProperty("lit");
            if (lit != null) state = state.with(lit, false);
        } else if (id.equals("tomato_crop")) {
            var age = state.<Integer>getProperty("age");
            if (age != null) state = state.with(age, 7);
        }
        CraftEngineBlocks.place(marker.getLocation(), state, true);
    }

    private static int weight(JsonObject obj) {
        return obj.has("weight") ? obj.get("weight").getAsInt() : 1;
    }

    private static int number(JsonElement value, Random random) {
        if (value.isJsonPrimitive()) return value.getAsInt();
        var range = value.getAsJsonObject();
        int min = range.get("min").getAsInt();
        return min + random.nextInt(range.get("max").getAsInt() - min + 1);
    }

    private boolean chef(Villager v) {
        return v.getPersistentDataContainer().has(JOB, PersistentDataType.LONG);
    }

    private void watch(Villager v) {
        if (!watching.add(v.getUniqueId())) return;
        v.getScheduler()
                .runAtFixedRate(
                        plugin,
                        t -> {
                            if (!v.isValid()) {
                                watching.remove(v.getUniqueId());
                                t.cancel();
                                return;
                            }
                            work(v);
                        },
                        () -> watching.remove(v.getUniqueId()),
                        40 + Math.floorMod(v.getUniqueId().hashCode(), 120),
                        120);
    }

    private static boolean stove(Block block) {
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                || !Bukkit.isOwnedByCurrentRegion(block)) return false;
        var state = CraftEngineBlocks.getCustomBlockState(block);
        return state != null && STOVE.equals(state.owner().value().id());
    }

    private void work(Villager v) {
        if (!v.isAdult() || !v.hasAI()) return;
        if (!chef(v)) {
            if (v.getProfession() != Villager.Profession.NONE
                    || v.getVillagerExperience() != 0
                    || v.getRecipeCount() > 0) return;
            Block center = v.getLocation().getBlock();
            for (int x = -4; x <= 4; x++)
                for (int z = -4; z <= 4; z++)
                    for (int y = -2; y <= 2; y++) {
                        Block b = center.getRelative(x, y, z);
                        if (!stove(b)) continue;
                        boolean occupied = false;
                        for (Villager other :
                                v.getWorld()
                                        .getNearbyEntitiesByType(
                                                Villager.class, b.getLocation(), 8)) {
                            if (!Bukkit.isOwnedByCurrentRegion(other) || other == v) continue;
                            if (other.getPersistentDataContainer()
                                            .getOrDefault(
                                                    JOB, PersistentDataType.LONG, Long.MIN_VALUE)
                                    == b.getBlockKey()) {
                                occupied = true;
                                break;
                            }
                        }
                        if (occupied) continue;
                        v.getPersistentDataContainer()
                                .set(JOB, PersistentDataType.LONG, b.getBlockKey());
                        v.setProfession(Villager.Profession.BUTCHER);
                        if (v.customName() == null)
                            v.customName(
                                    net.kyori.adventure.text.Component.translatable(
                                            "entity.kaleidoscopecookery.chef"));
                        unlock(v);
                        return;
                    }
            return;
        }
        unlock(v);
        var pdc = v.getPersistentDataContainer();
        Block job = v.getWorld().getBlockAtKey(pdc.get(JOB, PersistentDataType.LONG));
        long time = v.getWorld().getFullTime();
        if (v.getLocation().distanceSquared(job.getLocation()) > 36
                || !stove(job)
                || v.getWorld().getTime() > 12000
                || time - pdc.getOrDefault(RESTOCK, PersistentDataType.LONG, -12000L) < 6000)
            return;
        List<MerchantRecipe> restocked = new ArrayList<>(v.getRecipes());
        if (restocked.stream().noneMatch(r -> r.getUses() > 0)) return;
        for (var recipe : restocked) recipe.setUses(0);
        v.setRecipes(restocked);
        pdc.set(RESTOCK, PersistentDataType.LONG, time);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void interact(PlayerInteractEntityEvent e) {
        if (e.getRightClicked() instanceof Villager v) work(v);
    }

    @EventHandler(ignoreCancelled = true)
    public void career(VillagerCareerChangeEvent e) {
        if (chef(e.getEntity()) && e.getProfession() != Villager.Profession.BUTCHER)
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void acquire(VillagerAcquireTradeEvent e) {
        if (e.getEntity() instanceof Villager v && chef(v)) e.setCancelled(true);
    }

    private static ItemStack stack(String id, int count) {
        var item = InventoryUtils.createOrEmpty(Key.of(id));
        return item.isEmpty() ? null : ItemStackUtils.getBukkitStack(item.copyWithCount(count));
    }

    private void unlock(Villager v) {
        var data = v.getPersistentDataContainer();
        int done = data.getOrDefault(TIER, PersistentDataType.INTEGER, 0),
                level = v.getVillagerLevel();
        if (done >= level) return;
        List<MerchantRecipe> recipes = new ArrayList<>(v.getRecipes());
        for (int tier = done + 1; tier <= level; tier++) {
            List<JsonObject> choices = new ArrayList<>(offers.get(tier));
            Collections.shuffle(choices);
            int added = 0;
            for (var row : choices) {
                var recipe = recipe(row, tier);
                if (recipe != null) {
                    recipes.add(recipe);
                    if (++added == 2) break;
                }
            }
            if (added == 0) break;
            done = tier;
        }
        v.setRecipes(recipes);
        data.set(TIER, PersistentDataType.INTEGER, done);
    }

    private MerchantRecipe recipe(JsonObject row, int tier) {
        int coins = row.get("count").getAsInt();
        ItemStack sell = stack(row.get("sell").getAsString(), row.get("amount").getAsInt());
        if (sell == null) return null;
        if (row.has("ingredients")) {
            List<Key> inputs = new ArrayList<>();
            for (var entry : row.getAsJsonArray("ingredients"))
                inputs.add(Key.of(entry.getAsString()));
            boolean soup = row.get("station").getAsString().equals("stockpot");
            Key liquid = soup ? ItemKeys.WATER_BUCKET : null;
            ApplianceType type = soup ? ApplianceType.STOCKPOT : ApplianceType.POT;
            Key dish = Key.of(row.get("dish").getAsString());
            var registry = FoodRecipeRegistry.instance();
            var record =
                    registry.findBestFlexRecipe(type, inputs, liquid)
                            .filter(recipe -> recipe.result().equals(dish));
            if (record.isEmpty()) {
                record =
                        registry.flexRecipes(type).stream()
                                .filter(recipe -> recipe.result().equals(dish))
                                .findFirst();
                if (record.isEmpty()) return null;
                inputs.clear();
                for (var ingredient : record.get().perfect().entrySet()) {
                    if (InventoryUtils.createOrEmpty(ingredient.getKey()).isEmpty()) return null;
                    inputs.addAll(Collections.nCopies(ingredient.getValue(), ingredient.getKey()));
                }
                if (!record.get().liquids().isEmpty()) liquid = record.get().liquids().getFirst();
            }
            RecipeUtils.setRecipeItem(sell, record.get().id(), "flex", inputs, liquid);
        }
        if (tier == 5) {
            int cost = ThreadLocalRandom.current().nextInt(5, 20);
            coins += cost;
            sell = sell.enchantWithLevels(cost, true, new Random());
            var quick = Registry.ENCHANTMENT.get(KitchenEnchantments.QUICK);
            if (quick != null) sell.addUnsafeEnchantment(quick, 1 + (cost >= 15 ? 1 : 0));
        }
        ItemStack buy = stack(row.get("buy").getAsString(), coins);
        if (buy == null) return null;
        MerchantRecipe offer =
                new MerchantRecipe(
                        sell,
                        0,
                        row.get("uses").getAsInt(),
                        true,
                        row.get("xp").getAsInt(),
                        row.get("price").getAsFloat());
        offer.addIngredient(buy);
        return offer;
    }
}
