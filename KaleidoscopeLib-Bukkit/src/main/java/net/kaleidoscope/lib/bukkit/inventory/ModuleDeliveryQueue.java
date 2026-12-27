package net.kaleidoscope.lib.bukkit.inventory;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.inventory.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

final class ModuleDeliveryQueue implements DeliveryQueue,Listener {
    private final ModuleContext context;
    private final InventoryService inventory;
    private final InventoryService.DeliveryMode mode;
    private final ItemReturnLedger ledger;
    private final Set<UUID> scheduled=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    ModuleDeliveryQueue(ModuleContext context,InventoryService inventory,String name,InventoryService.DeliveryMode mode){
        this.context=context;this.inventory=inventory;this.mode=Objects.requireNonNull(mode);
        try{ledger=new ItemReturnLedger(context.dataDirectory().resolve(name));}
        catch(IOException error){throw new IllegalStateException("Cannot load pending item returns: "+name,error);}
        context.registerListener(this);
        context.scheduler().global(()->context.owner().getServer().getOnlinePlayers().forEach(this::retry));
    }
    InventoryService.DeliveryMode mode(){return mode;}
    public void remember(UUID ticket,UUID player,ItemStack item)throws IOException{
        if(closed)throw new IllegalStateException("Delivery queue closed");
        if(InventoryTransactions.empty(item))throw new IllegalArgumentException("Cannot queue an empty item");
        ledger.remember(ticket,player,item.serializeAsBytes());
    }
    public void defer(Player player,ItemStack item){
        if(InventoryTransactions.empty(item))return;
        try{remember(UUID.randomUUID(),player.getUniqueId(),item);}
        catch(IOException error){context.logger().log(Level.SEVERE,"Return retained in memory; durability failed for "+player.getUniqueId(),error);}
        retry(player);
    }
    private boolean active(){return !closed&&context.active();}
    public void retry(Player player){
        UUID id=player.getUniqueId();if(!active()||ledger.first(id)==null||!scheduled.add(id))return;
        try{context.scheduler().entity(player,()->{
            boolean delivered=false;
            try{delivered=claim(player);}finally{scheduled.remove(id);if(delivered&&mode!=InventoryService.DeliveryMode.ONE_AT_A_TIME&&ledger.first(id)!=null)retry(player);}
        },()->scheduled.remove(id));}
        catch(RuntimeException error){scheduled.remove(id);throw error;}
    }
    private boolean claim(Player player){
        if(!active()||!Bukkit.isOwnedByCurrentRegion(player))return false;
        var all=ledger.entries(player.getUniqueId());
        var entries=mode==InventoryService.DeliveryMode.ONE_AT_A_TIME&&!all.isEmpty()?List.of(all.getFirst()):all;
        if(entries.isEmpty())return false;
        try{
            var outputs=entries.stream().map(entry->{var item=ItemStack.deserializeBytes(entry.item());if(InventoryTransactions.empty(item))throw new IllegalArgumentException("Empty saved return");return item;}).toList();
            java.util.function.BooleanSupplier valid=()->active()&&entries.stream().allMatch(ledger::contains);
            java.util.function.BooleanSupplier commit=()->{
                try{return active()&&ledger.acknowledgeAll(entries);}catch(IOException error){throw new IllegalStateException("Could not persist return acknowledgement; inventory rolled back",error);}
            };
            if(mode==InventoryService.DeliveryMode.DROP_AT_PLAYER)return inventory.drop(outputs.stream().map(item->new InventoryService.WorldOutput(player.getLocation(),item,drop->{},true)).toList(),valid,commit);
            return inventory.claim(player,outputs,valid,commit);
        }catch(RuntimeException error){context.logger().log(Level.WARNING,"Item returns retained for "+player.getUniqueId(),error);return false;}
    }
    @EventHandler public void joined(PlayerJoinEvent event){retry(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void interact(PlayerInteractEvent event){retry(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void held(PlayerItemHeldEvent event){retry(event.getPlayer());}
    public void close(){closed=true;scheduled.clear();HandlerList.unregisterAll(this);}
}
