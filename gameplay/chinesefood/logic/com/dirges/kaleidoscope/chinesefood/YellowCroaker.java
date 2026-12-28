package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.util.Items;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Cod;
import org.bukkit.entity.PufferFish;
import org.bukkit.entity.Salmon;
import org.bukkit.entity.TropicalFish;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;

/** Vanilla fish provide AI, bucket placement and dispenser checks. A persistent marker distinguishes croakers. */
final class YellowCroaker implements Listener {
    static final String FISH = "kaleidoscope_chinesefood:yellow_croaker";
    private static final NamespacedKey MARKER = new NamespacedKey("kaleidoscope_chinesefood", "yellow_croaker");
    private final ModulePlugin plugin;
    private final Map<Spot, Pending> pending = new ConcurrentHashMap<>();
    private record Spot(UUID world, int x, int y, int z) {
        static Spot at(Block block) {
            return new Spot(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }
    private record Pending(boolean egg, long tick) {}

    YellowCroaker(ModulePlugin plugin) { this.plugin = plugin; }

    private void expect(Block block, boolean egg) {
        var spot = Spot.at(block);
        var operation = new Pending(egg, block.getWorld().getGameTime());
        pending.put(spot, operation);
        ModuleTasks.region().run(plugin, block.getWorld(), spot.x >> 4, spot.z >> 4, task -> pending.remove(spot, operation));
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void release(PlayerBucketEmptyEvent event) {
        if (event.getBucket() == Material.TROPICAL_FISH_BUCKET
                && (FISH + "_bucket").equals(Items.id(event.getPlayer().getInventory().getItem(event.getHand()))))
            expect(event.getBlock(), false);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void egg(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null
                || event.getItem() == null || event.getMaterial() != Material.TROPICAL_FISH_SPAWN_EGG
                || !(FISH + "_spawn_egg").equals(Items.id(event.getItem()))) return;
        var block = event.getClickedBlock();
        expect(block.isPassable() ? block : block.getRelative(event.getBlockFace()), true);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void dispense(BlockDispenseEvent event) {
        if (event.getBlock().getType() != Material.DISPENSER || !(event.getBlock().getBlockData() instanceof Directional dir)) return;
        var item = event.getItem();
        if (item.getType() != Material.TROPICAL_FISH_BUCKET && item.getType() != Material.TROPICAL_FISH_SPAWN_EGG) return;
        String id = Items.id(item);
        if ((FISH + "_bucket").equals(id) || (FISH + "_spawn_egg").equals(id))
            expect(event.getBlock().getRelative(dir.getFacing()), id.endsWith("_egg"));
    }

    private static boolean marked(TropicalFish fish) {
        return fish.getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE);
    }

    private static void paint(TropicalFish fish) {
        fish.getPersistentDataContainer().set(MARKER, PersistentDataType.BYTE, (byte)1);
        fish.setPattern(TropicalFish.Pattern.BLOCKFISH);
        fish.setBodyColor(DyeColor.YELLOW);
        fish.setPatternColor(DyeColor.ORANGE);
        fish.setCustomNameVisible(false);
    }

    // Sum of the default WATER_AMBIENT weights for these 26.2 biomes, plus the new entry's weight.
    static int pool(String biome) {
        return switch (biome) {
            case "minecraft:ocean" -> 10 + 10;
            case "minecraft:cold_ocean" -> 30 + 10;
            case "minecraft:lukewarm_ocean" -> 45 + 10;
            default -> 0;
        };
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void spawn(CreatureSpawnEvent event) {
        var reason = event.getSpawnReason();
        var entity = event.getEntity();
        if (reason != SpawnReason.NATURAL) {
            if (!(entity instanceof TropicalFish fish) || pending.isEmpty()) return;
            // BUCKET was added after the minimum Paper API. Older releases only expose the fish flag.
            boolean bucket = fish.isFromBucket() || reason.name().equals("BUCKET");
            if (!bucket && reason != SpawnReason.SPAWNER_EGG && reason != SpawnReason.DISPENSE_EGG) return;
            var spot = Spot.at(entity.getLocation().getBlock());
            var operation = pending.get(spot);
            if (operation != null && operation.tick == entity.getWorld().getGameTime()
                    && operation.egg != bucket && pending.remove(spot, operation)) paint(fish);
            return;
        }
        if (!(entity instanceof Cod || entity instanceof Salmon || entity instanceof PufferFish || entity instanceof TropicalFish)) return;
        Location at = event.getLocation();
        int total = pool(at.getBlock().getBiome().getKey().toString());
        if (total == 0 || ThreadLocalRandom.current().nextInt(total) >= 10) return;
        if (entity instanceof TropicalFish fish) {
            paint(fish);
        } else {
            var fish = at.getWorld().spawn(at, TropicalFish.class, YellowCroaker::paint);
            if (fish.isValid()) event.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=true)
    public void bucket(PlayerBucketFishEvent event) {
        if (!(event.getEntity() instanceof TropicalFish fish) || !marked(fish)) return;
        var bucket = Items.create(FISH + "_bucket", 1);
        if (bucket == null) {
            event.setCancelled(true);
            return;
        }
        if (fish.customName() != null) bucket.editMeta(meta -> meta.displayName(fish.customName()));
        if (!event.getEntityBucket().setItemMeta(bucket.getItemMeta())) event.setCancelled(true);
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=true)
    public void death(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof TropicalFish fish) || !marked(fish)) return;
        var item = Items.create(FISH, 1);
        if (item == null) return;
        // Preserve the native fish pool's independent bone meal roll and third-party drops.
        for (var it = event.getDrops().listIterator(); it.hasNext();) {
            var previous = it.next();
            if (previous.getType() == Material.TROPICAL_FISH && !previous.hasItemMeta()) {
                it.set(item);
                break;
            }
        }
    }
}
