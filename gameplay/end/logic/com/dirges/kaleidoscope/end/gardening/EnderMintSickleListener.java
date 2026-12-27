package com.dirges.kaleidoscope.end.gardening;

import com.dirges.kaleidoscope.cookery.stations.events.SickleHarvestEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Bukkit;
import org.bukkit.event.*;

/** Optional Kitchen bridge; its default crop fallback would pass the enchanted sickle as the loot tool. */
public final class EnderMintSickleListener implements Listener {
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true) public void harvest(SickleHarvestEvent event){
        var at=event.block().getLocation();if(!Bukkit.isOwnedByCurrentRegion(at)||!Bukkit.isOwnedByCurrentRegion(event.player()))return;
        var behavior=EnderMintBehavior.from(CraftEngineBlocks.getCustomBlockState(event.block()));if(behavior==null)return;
        event.setCancelled(true);event.setCostDurability(behavior.harvest(event.player(),at,true));
    }
}
