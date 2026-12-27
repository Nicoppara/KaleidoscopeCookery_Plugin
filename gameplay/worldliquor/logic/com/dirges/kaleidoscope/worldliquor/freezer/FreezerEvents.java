package com.dirges.kaleidoscope.worldliquor.freezer;

import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;

public final class FreezerEvents implements Listener {
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void drops(BlockBreakEvent event) {
        var block=event.getBlock(); var controller=FreezerBehavior.controller(block.getWorld(),new BlockPos(block.getX(),block.getY(),block.getZ()));
        if (controller!=null) controller.suppressDrops(!event.isDropItems() || event.getPlayer().getGameMode()==GameMode.CREATIVE);
    }
}
