package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Snowball;
import org.bukkit.event.block.BlockIgniteEvent;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Sample each column once, then resolve and change blocks only on their owning region. */
final class MolotovFire {
    private record Candidate(Location location, BlockData previous, Object facing) { }
    private final KaleidoscopeTavernPlugin plugin;
    private volatile boolean closed;
    MolotovFire(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }
    void close() { closed = true; }
    void ignite(Snowball projectile, UUID player, Object facing, Location impact) {
        if (!TavernProtection.allowedOwner(player,impact)) return;
        int centerX = impact.getBlockX(), centerY = impact.getBlockY(), centerZ = impact.getBlockZ();
        World world = impact.getWorld();
        for (var column : MolotovTrajectory.columns(() -> ThreadLocalRandom.current().nextFloat())) {
            int x = centerX + column.x(), z = centerZ + column.z();
            dispatch(new Location(world, x, centerY, z), () -> {
                for (int dy = -1; dy <= 1; dy++) {
                    Location location = new Location(world, x, centerY + dy, z);
                    if (NativeMolotov.fire(location, facing) == null) continue;
                    var candidate = new Candidate(location, location.getBlock().getBlockData(), facing);
                    apply(projectile, candidate, player);
                    break;
                }
            });
        }
        world.playSound(impact, "minecraft:item.firecharge.use", SoundCategory.BLOCKS, 2, 1);
        world.playSound(impact, "minecraft:block.glass.break", SoundCategory.BLOCKS, 2, 1);
        world.spawnParticle(Particle.FLAME, impact.clone().add(0, .5, 0), 30, 3, 1, 3, .1);
        world.spawnParticle(Particle.SMOKE, impact.clone().add(0, .5, 0), 20, 3, 1, 3, .1);
    }
    private void dispatch(Location location, Runnable action) {
        if (closed || !plugin.isEnabled() || !location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return;
        Runnable checked = () -> { if (!closed && plugin.isEnabled() && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) action.run(); };
        if (Bukkit.isOwnedByCurrentRegion(location)) checked.run();
        else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, location, checked);
    }
    private void apply(Snowball source, Candidate candidate, UUID owner) {
        if (!TavernProtection.allowedOwner(owner,candidate.location)) return;
        if (closed || !plugin.isEnabled()) return;
        var block = candidate.location.getBlock();
        if (!block.getBlockData().equals(candidate.previous)) return;
        BlockData fire = NativeMolotov.fire(candidate.location, candidate.facing);
        if (fire == null) return;
        var event = new BlockIgniteEvent(block, BlockIgniteEvent.IgniteCause.FIREBALL, source);
        if (!event.callEvent() || closed || !plugin.isEnabled() || !block.getBlockData().equals(candidate.previous)) return;
        // Event listeners may change supporting blocks without changing the target cell.
        fire = NativeMolotov.fire(candidate.location, candidate.facing);
        if (fire != null && TavernProtection.allowedOwner(owner,candidate.location)) block.setBlockData(fire, true);
    }
}
