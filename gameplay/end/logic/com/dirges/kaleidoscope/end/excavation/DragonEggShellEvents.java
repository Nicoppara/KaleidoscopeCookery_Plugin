package com.dirges.kaleidoscope.end.excavation;

import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockAttemptPlaceEvent;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;

public final class DragonEggShellEvents implements Listener {
    private static final net.momirealms.craftengine.core.util.Key SHELL =
            net.momirealms.craftengine.core.util.Key.of(DragonEggShellBehavior.ID);

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void place(CustomBlockAttemptPlaceEvent event) {
        if (!SHELL.equals(event.customBlock().id())) return;
        var player = event.player();
        var at = event.location();
        if (!Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(at)
                || !BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.PLACE, at)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drops(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || !SHELL.equals(state.owner().value().id())) return;
        var controller = DragonEggShellBehavior.controller(block.getLocation());
        if (controller != null) controller.drops(event.isDropItems());
    }
}
