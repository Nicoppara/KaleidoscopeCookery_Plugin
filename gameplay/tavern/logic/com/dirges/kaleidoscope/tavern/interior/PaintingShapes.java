package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.tavern.block.StateBlockShape;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;

import java.util.ArrayList;
import java.util.List;

/** Native painting outlines, collisions and bucket protection. No per-tick listeners. */
public final class PaintingShapes implements Listener, AutoCloseable {
    private final List<StateBlockShape> bindings = new ArrayList<>();

    @EventHandler(priority = EventPriority.MONITOR)
    public synchronized void load(CraftEngineReloadEvent event) {
        close();
        try {
            for (var definition : CraftEngineBlocks.loadedBlocks().values()) {
                var behavior = definition.defaultState().behavior().getFirst(PaintingPlacement.class);
                if (behavior == null) continue;
                var shape = new StateBlockShape(definition.id().asString(), behavior::outline, true);
                bindings.add(shape);
                shape.bind();
            }
        } catch (RuntimeException | Error error) {
            try { close(); } catch (RuntimeException restoration) { error.addSuppressed(restoration); }
            throw error;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fill(PlayerBucketFillEvent event) {
        if (event.getBucket() == Material.BUCKET) protectWaterCell(event, true, net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void empty(PlayerBucketEmptyEvent event) {
        if (event.getBucket() == Material.WATER_BUCKET) protectWaterCell(event, false, net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE);
    }

    private static void protectWaterCell(PlayerBucketEvent event, boolean wet, net.kaleidoscope.lib.api.protection.ProtectionService.Action flag) {
        var player = event.getPlayer();
        var target = event.getBlock();
        if (target.getWorld() != player.getWorld() || !Bukkit.isOwnedByCurrentRegion(player)
                || !Bukkit.isOwnedByCurrentRegion(target)) return;
        var state = CraftEngineBlocks.getCustomBlockState(target);
        if (state == null || state.isEmpty() || state.behavior().getFirst(PaintingPlacement.class) == null
                || Boolean.TRUE.equals(state.get(state.<Boolean>getProperty("waterlogged"))) != wet) return;
        // A waterlogged block can be the actual target for either action. The clicked face can
        // direct another protection listener to a different, unprotected block. Use the native event's target.
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, flag, target.getLocation())) {
            event.setCancelled(true);
        }
    }

    @Override
    public synchronized void close() {
        RuntimeException first = null;
        for (int i = bindings.size() - 1; i >= 0; i--) {
            try { bindings.get(i).close(); }
            catch (RuntimeException error) {
                if (first == null) first = error;
                else first.addSuppressed(error);
            }
        }
        bindings.clear();
        if (first != null) throw first;
    }
}
