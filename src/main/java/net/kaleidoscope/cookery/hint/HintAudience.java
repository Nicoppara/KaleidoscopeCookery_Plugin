package net.kaleidoscope.cookery.hint;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.entity.player.Player;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class HintAudience implements Listener {
    private final Map<World, Long2ObjectOpenHashMap<Set<IngredientHints>>> worlds = new HashMap<>();

    void add(IngredientHints hints) {
        worlds.computeIfAbsent(hints.world(), ignored -> new Long2ObjectOpenHashMap<>())
                .computeIfAbsent(key(hints.chunkX(), hints.chunkZ()), ignored -> new HashSet<>()).add(hints);
    }

    void remove(IngredientHints hints) {
        var index = worlds.get(hints.world());
        if (index == null) {
            return;
        }
        long key = key(hints.chunkX(), hints.chunkZ());
        var bucket = index.get(key);
        if (bucket != null && bucket.remove(hints) && bucket.isEmpty()) {
            index.remove(key);
            if (index.isEmpty()) {
                worlds.remove(hints.world());
            }
        }
    }

    void clear() {
        worlds.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        moved(event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        moved(event);
    }

    private void moved(PlayerMoveEvent event) {
        if (worlds.isEmpty() || event.getTo() == null) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        int oldX = from.getBlockX() >> 4;
        int oldZ = from.getBlockZ() >> 4;
        int newX = to.getBlockX() >> 4;
        int newZ = to.getBlockZ() >> 4;
        boolean sameWorld = from.getWorld() == to.getWorld();
        if (sameWorld && oldX == newX && oldZ == newZ) {
            return;
        }

        Player player = BukkitAdaptor.adapt(event.getPlayer());
        if (player != null) {
            edge(player, worlds.get(from.getWorld()), oldX, oldZ, newX, newZ, sameWorld, false);
            edge(player, worlds.get(to.getWorld()), newX, newZ, oldX, oldZ, sameWorld, true);
        }
    }

    private void edge(Player player, Long2ObjectOpenHashMap<Set<IngredientHints>> index,
                      int x, int z, int otherX, int otherZ, boolean sameWorld, boolean entering) {
        if (index == null) {
            return;
        }
        for (int cx = x - 1; cx <= x + 1; cx++) {
            for (int cz = z - 1; cz <= z + 1; cz++) {
                if (sameWorld && adjacent(cx, cz, otherX, otherZ)) {
                    continue;
                }
                var bucket = index.get(key(cx, cz));
                if (bucket != null) {
                    for (IngredientHints hints : bucket) {
                        if (entering) {
                            hints.enter(player);
                        } else {
                            hints.hide(player);
                        }
                    }
                }
            }
        }
    }

    static boolean adjacent(int x, int z, int otherX, int otherZ) {
        return Math.abs(x - otherX) <= 1 && Math.abs(z - otherZ) <= 1;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }
}
