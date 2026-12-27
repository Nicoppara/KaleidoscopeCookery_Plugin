package com.dirges.kaleidoscope.tavern.cellar;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;

public final class PressingTubEvents implements Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drops(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null) return;
        var tub = state.behavior().getFirst(PressingTubBehavior.class);
        if (tub == null) return;
        BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var contents = PressingTubBehavior.controller(block.getWorld(), pos);
        if (contents == null) return;
        boolean drop = event.isDropItems() && event.getPlayer().getGameMode() != GameMode.CREATIVE;
        contents.suppressDrops(!drop);
    }
}
