package net.kaleidoscope.lib.bukkit.inventory;

import org.bukkit.Bukkit;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.Plugin;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import java.util.logging.Logger;

/** Recovers failed output entities on load without touching their original inventory or item components. */
final class EntityRollbackRecovery implements Listener {
    private final EntityRollbackLedger ledger;
    private final Logger logger;
    private final SharedEntityRollback cleanup;
    EntityRollbackRecovery(EntityRollbackLedger ledger,Logger logger,SharedEntityRollback cleanup){this.ledger=ledger;this.logger=logger;this.cleanup=cleanup;}
    void remember(java.util.UUID id)throws java.io.IOException{ledger.remember(id);}
    boolean blocked(Item item){return ledger.contains(item.getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST) public void pickup(EntityPickupItemEvent event){if(blocked(event.getItem()))event.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void hopper(InventoryPickupItemEvent event){if(blocked(event.getItem()))event.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void merge(ItemMergeEvent event){if(blocked(event.getEntity())||blocked(event.getTarget()))event.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void loaded(EntitiesLoadEvent event){for(var entity:event.getEntities())recover(entity);}
    @EventHandler(priority=EventPriority.LOWEST) public void added(EntityAddToWorldEvent event){
        var entity=event.getEntity();if(entity instanceof Item item&&blocked(item))cleanup.queue(item);
    }
    private void recover(Entity entity){if(entity instanceof Item item&&blocked(item))cleanup.discard(item);}
    void recoverLoaded(Plugin plugin){
        if(ledger.isEmpty())return;
        // Actual 26.3 getLoadedChunks iterates a concurrent coordinate table, not mutable world entities.
        for(var world:Bukkit.getWorlds())for(var chunk:world.getLoadedChunks()){
            int x=chunk.getX(),z=chunk.getZ();
            org.bukkit.Bukkit.getRegionScheduler().run(plugin,world,x,z,task->{
                if(!plugin.isEnabled()||!world.isChunkLoaded(x,z)||!Bukkit.isOwnedByCurrentRegion(world,x,z)||!chunk.isEntitiesLoaded())return;
                for(var entity:chunk.getEntities())recover(entity);
            });
        }
    }
}
