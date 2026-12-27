package com.dirges.kaleidoscope.tavern.cellar;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.Location;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;

public final class BarrelEvents implements Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drops(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.behavior().getFirst(BarrelBehavior.class) == null) return;
        var origin = BarrelBehavior.origin(new BlockPos(block.getX(), block.getY(), block.getZ()), state);
        if (!BarrelBehavior.owned(block.getWorld(), origin)) return;
        var entity = BukkitAdaptor.adapt(block.getWorld()).storageWorld().getBlockEntityAtIfLoaded(origin, false);
        var controller = entity == null ? null : entity.controller.get(BarrelController.class, 0);
        if (controller != null) controller.suppressDrops(!event.isDropItems() || event.getPlayer().getGameMode() == org.bukkit.GameMode.CREATIVE);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakBarrel(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.behavior().getFirst(BarrelBehavior.class) == null || !BarrelBehavior.formed(state)) return;
        BlockPos origin = BarrelBehavior.origin(new BlockPos(block.getX(), block.getY(), block.getZ()), state);
        for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            BlockPos pos = origin.offset(x, y, z);
            if (!BarrelBehavior.owned(block.getWorld(), pos) || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(event.getPlayer(), net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK,
                    new Location(block.getWorld(), pos.x(), pos.y(), pos.z()))) {
                event.setCancelled(true); event.getPlayer().sendMessage("酒桶结构尚未全部加载，或其中一部分受到保护，暂时无法拆除。"); return;
            }
        }
    }
}
