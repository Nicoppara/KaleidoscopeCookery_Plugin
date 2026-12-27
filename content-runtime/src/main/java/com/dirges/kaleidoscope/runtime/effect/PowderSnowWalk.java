package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Per-viewer collision prediction: the terrain and other players' views are never changed. */
final class PowderSnowWalk {
    private record Pos(int x, int y, int z) { }
    private record Chunk(int x, int z) { }
    private static final class State {
        World world;
        long generation;
        Set<Pos> shown = Set.of();
    }
    private final CookeryEffects effects;
    private final EffectModule plugin;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    PowderSnowWalk(CookeryEffects effects, EffectModule plugin) { this.effects = effects; this.plugin = plugin; }

    void update(Player player) {
        if (player.isSneaking() || player.getFallDistance() > 2.5) { clear(player); return; }
        BlockDefinition surface = CraftEngineBlocks.byId(Key.of(plugin.namespace() + ":powder_snow_surface"));
        if (surface == null || surface.defaultState().visualBlockState() == null) return;
        BlockData visual = BlockStateUtils.fromBlockData(surface.defaultState().visualBlockState().minecraftState());
        Location origin = player.getLocation();
        World world = origin.getWorld();
        State state = states.computeIfAbsent(player.getUniqueId(), uuid -> new State());
        long generation = ++state.generation;
        int y = origin.getBlockY() - 1;
        Map<Chunk, List<Pos>> chunks = new HashMap<>();
        for (int x = origin.getBlockX() - 2; x <= origin.getBlockX() + 2; x++) for (int z = origin.getBlockZ() - 2; z <= origin.getBlockZ() + 2; z++) {
            chunks.computeIfAbsent(new Chunk(x >> 4, z >> 4), ignored -> new ArrayList<>()).add(new Pos(x, y, z));
        }
        Set<Pos> desired = ConcurrentHashMap.newKeySet();
        AtomicInteger pending = new AtomicInteger(chunks.size());
        for (Map.Entry<Chunk, List<Pos>> entry : chunks.entrySet()) {
            Chunk chunk = entry.getKey();
            net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, world, chunk.x, chunk.z, () -> {
                if (world.isChunkLoaded(chunk.x, chunk.z) && y >= world.getMinHeight() && y < world.getMaxHeight()) {
                    for (Pos pos : entry.getValue()) if (world.getBlockAt(pos.x, pos.y, pos.z).getType() == Material.POWDER_SNOW) desired.add(pos);
                }
                if (pending.decrementAndGet() == 0) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
                    if (states.get(player.getUniqueId()) != state || state.generation != generation) return;
                    if (!effects.has(player.getUniqueId(), "kaleidoscopecookery:tundra_strider") || player.isSneaking() || !player.getWorld().equals(world)) { clear(player); return; }
                    if (state.world != null && state.world.equals(world)) for (Pos previous : state.shown) if (!desired.contains(previous)) restore(player, state.world, previous);
                    state.world = world;
                    state.shown = Set.copyOf(desired);
                    for (Pos pos : desired) player.sendBlockChange(new Location(world, pos.x, pos.y, pos.z), visual);
                }, null);
            });
        }
    }

    void clear(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state != null && state.world != null) for (Pos pos : state.shown) restore(player, state.world, pos);
    }
    void quit(Player player) { states.remove(player.getUniqueId()); }

    private void restore(Player player, World world, Pos pos) {
        Plugin owner = plugin.isEnabled() ? plugin : net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
        if (owner == null || !owner.isEnabled()) return;
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(owner, world, pos.x >> 4, pos.z >> 4, () -> {
            if (!world.isChunkLoaded(pos.x >> 4, pos.z >> 4)) return;
            BlockData actual = world.getBlockAt(pos.x, pos.y, pos.z).getBlockData();
            if (!owner.isEnabled()) return;
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(owner, task -> {
                State current = states.get(player.getUniqueId());
                if (player.getWorld().equals(world) && (current == null || !world.equals(current.world) || !current.shown.contains(pos))) {
                    player.sendBlockChange(new Location(world, pos.x, pos.y, pos.z), actual);
                }
            }, null);
        });
    }
}
