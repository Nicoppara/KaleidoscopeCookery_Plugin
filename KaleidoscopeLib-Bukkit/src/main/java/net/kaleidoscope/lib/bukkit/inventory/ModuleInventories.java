package net.kaleidoscope.lib.bukkit.inventory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.inventory.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;

/** Inventory publication and source commitment share one player-thread transaction. */
public final class ModuleInventories implements InventoryService,AutoCloseable {
    private static final Set<UUID> CLAIMING=ConcurrentHashMap.newKeySet();
    private final ModuleContext context;
    private final SharedEntityRollback cleanup;
    private final Map<String,ModuleDeliveryQueue> queues=new HashMap<>();
    private volatile boolean closed;
    public ModuleInventories(ModuleContext context,SharedEntityRollback cleanup){
        this.context=context;this.cleanup=cleanup;
        cleanup.importLedger(context.dataDirectory().resolve("rollback-entities-v1.txt"));
    }
    public synchronized DeliveryQueue deliveryQueue(String name,DeliveryMode mode){
        if(closed)throw new IllegalStateException("Inventory service closed");
        if(name==null||!name.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]*")||name.contains(".."))throw new IllegalArgumentException("Expected a module-local queue filename");
        var previous=queues.get(name);
        if(previous!=null){if(previous.mode()!=mode)throw new IllegalArgumentException("Queue mode already chosen");return previous;}
        var queue=new ModuleDeliveryQueue(context,this,name,mode);queues.put(name,queue);return queue;
    }
    public synchronized void close(){closed=true;queues.values().forEach(ModuleDeliveryQueue::close);queues.clear();}
    public boolean drop(List<WorldOutput> outputs,BooleanSupplier valid,BooleanSupplier commit){
        if(outputs.isEmpty())throw new IllegalArgumentException("Missing world outputs");
        var prepared=List.copyOf(outputs);var offered=new ArrayList<org.bukkit.entity.Item>();boolean committed=false;
        try{
            if(!active()||!known(prepared)||!valid.getAsBoolean()||!active())return false;
            for(var output:prepared){
                if(!active()||!known(prepared))return false;
                var location=output.location();int count=offered.size();
                java.util.function.Consumer<org.bukkit.entity.Item> initialize=item->{offered.add(item);output.initialize().accept(item);};
                var drop=output.natural()?location.getWorld().dropItemNaturally(location,output.item(),initialize):location.getWorld().dropItem(location,output.item(),initialize);
                if(offered.size()!=count+1||offered.get(count)!=drop||!active())return false;
            }
            var expected=prepared.stream().map(WorldOutput::item).toList();
            if(!known(prepared)||!dropsValid(offered,expected)||!valid.getAsBoolean()||!active()||!dropsValid(offered,expected))return false;
            committed=commit.getAsBoolean();return committed;
        }finally{if(!committed)for(var drop:offered)cleanup.discard(drop);}
    }
    private boolean known(List<WorldOutput> outputs){return outputs.stream().allMatch(output->{var at=output.location();return at.getWorld()!=null&&at.getWorld().isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4)&&Bukkit.isOwnedByCurrentRegion(at);});}
    private boolean active(){return !closed&&context.active();}
    public boolean claim(Player player,List<ItemStack> outputs,BooleanSupplier sourceValid,BooleanSupplier commit){return transfer(player,outputs,null,false,null,null,sourceValid,commit);}
    public boolean exchange(Player player,EquipmentSlot hand,ItemStack output,BooleanSupplier sourceValid,BooleanSupplier commit){
        checkHand(hand);return transfer(player,List.of(output),hand,false,null,null,sourceValid,commit);
    }
    /** Shaker ingredients consume one portion even in creative, returning zero or more containers. */
    public boolean consume(Player player,EquipmentSlot hand,List<ItemStack> outputs,boolean consumeCreative,BooleanSupplier sourceValid,BooleanSupplier commit){
        checkHand(hand);return transfer(player,outputs,hand,consumeCreative,null,null,sourceValid,commit);
    }
    public boolean replaceHand(Player player,EquipmentSlot hand,ItemStack expected,ItemStack replacement,List<ItemStack> outputs,BooleanSupplier sourceValid,BooleanSupplier commit){
        checkHand(hand);return transfer(player,outputs,null,false,Map.of(hand,expected),Map.of(hand,replacement),sourceValid,commit);
    }
    public boolean replaceHands(Player player,ItemStack main,ItemStack off,ItemStack nextMain,ItemStack nextOff,List<ItemStack> outputs,BooleanSupplier sourceValid,BooleanSupplier commit){
        return transfer(player,outputs,null,false,Map.of(EquipmentSlot.HAND,main,EquipmentSlot.OFF_HAND,off),Map.of(EquipmentSlot.HAND,nextMain,EquipmentSlot.OFF_HAND,nextOff),sourceValid,commit);
    }
    public boolean exchangeInventory(Player player,List<ItemStack> expected,List<ItemStack> replacement,List<ItemStack> outputs,BooleanSupplier sourceValid,BooleanSupplier commit){
        if(expected.size()!=41||replacement.size()!=41)throw new IllegalArgumentException("Expected full inventory snapshots");
        return transfer(player,outputs,null,false,null,null,sourceValid,commit,expected,replacement);
    }
    private void checkHand(EquipmentSlot hand){if(hand!=EquipmentSlot.HAND&&hand!=EquipmentSlot.OFF_HAND)throw new IllegalArgumentException("Expected a player hand");}
    private boolean active(Player player,PlayerInventory inventory){return active()&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==player&&player.getInventory()==inventory;}
    private boolean transfer(Player player,List<ItemStack> outputs,EquipmentSlot hand,boolean consumeCreative,Map<EquipmentSlot,ItemStack> expected,Map<EquipmentSlot,ItemStack> replacement,BooleanSupplier sourceValid,BooleanSupplier commit){
        return transfer(player,outputs,hand,consumeCreative,expected,replacement,sourceValid,commit,null,null);
    }
    private boolean transfer(Player player,List<ItemStack> outputs,EquipmentSlot hand,boolean consumeCreative,Map<EquipmentSlot,ItemStack> expected,Map<EquipmentSlot,ItemStack> replacement,BooleanSupplier sourceValid,BooleanSupplier commit,List<ItemStack> expectedInventory,List<ItemStack> replacementInventory){
        if(!active()||!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==GameMode.SPECTATOR)return false;
        outputs=copyItems(outputs);
        if(expectedInventory!=null){expectedInventory=copyItems(expectedInventory);replacementInventory=copyItems(replacementInventory);}
        if(expected!=null){expected=copyHands(expected);replacement=copyHands(replacement);}
        var inventory=player.getInventory();if(!active(player,inventory))return false;
        UUID id=player.getUniqueId();if(!CLAIMING.add(id))return false;var offered=new ArrayList<org.bukkit.entity.Item>();boolean committed=false;
        try{
            var origin=player.getLocation();var mode=player.getGameMode();int selected=inventory.getHeldItemSlot();var before=InventoryTransactions.snapshot(inventory);
            BooleanSupplier ready=()->active(player,inventory)&&origin.equals(player.getLocation())&&mode==player.getGameMode()&&selected==inventory.getHeldItemSlot();
            if(!sourceValid.getAsBoolean()||!ready.getAsBoolean()||!InventoryTransactions.matches(inventory,before))return false;
            int handSlot=hand==null?-1:hand==EquipmentSlot.HAND?selected:40;List<ItemStack> base=before;
            if(expectedInventory!=null){if(!InventoryTransactions.same(before,expectedInventory))return false;base=replacementInventory;}
            if(replacement!=null){
                base=new ArrayList<>(before);
                for(var entry:replacement.entrySet()){int slot=entry.getKey()==EquipmentSlot.HAND?selected:40;if(!before.get(slot).equals(expected.get(entry.getKey())))return false;base.set(slot,entry.getValue());}
            }
            var plan=InventoryTransactions.plan(base,selected,outputs,replacement==null?handSlot:-1,mode==GameMode.CREATIVE&&!consumeCreative);
            var plannedInventory=plan.inventory();var plannedExcess=plan.excess();
            for(var excess:plannedExcess){
                if(!ready.getAsBoolean())return false;
                var drop=origin.getWorld().dropItem(origin,excess.clone(),item->offered.add(item));
                if(!ready.getAsBoolean()||!Bukkit.isOwnedByCurrentRegion(drop)||!drop.isValid()||!InventoryTransactions.same(List.of(drop.getItemStack()),List.of(excess)))return false;
            }
            if(!ready.getAsBoolean()||!sourceValid.getAsBoolean()||!ready.getAsBoolean()||!InventoryTransactions.matches(inventory,before))return false;
            if(!dropsValid(offered,plannedExcess))return false;
            BooleanSupplier owned=()->Bukkit.isOwnedByCurrentRegion(player)&&player.getInventory()==inventory;
            committed=InventoryTransactions.commitSource(inventory,before,plannedInventory,owned,()->{
                if(!ready.getAsBoolean()||!InventoryTransactions.matches(inventory,plannedInventory)||!dropsValid(offered,plannedExcess))return false;
                return commit.getAsBoolean();
            });return committed;
        }finally{try{if(!committed)for(var drop:offered)cleanup.discard(drop);}finally{CLAIMING.remove(id);}}
    }
    private static List<ItemStack> copyItems(List<ItemStack> items){return items.stream().map(InventoryTransactions::copy).toList();}
    private static Map<EquipmentSlot,ItemStack> copyHands(Map<EquipmentSlot,ItemStack> items){var copy=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);items.forEach((slot,item)->copy.put(slot,InventoryTransactions.copy(item)));return copy;}
    private boolean dropsValid(List<org.bukkit.entity.Item> offered,List<ItemStack> expected){if(offered.size()!=expected.size())return false;for(int index=0;index<offered.size();index++){var drop=offered.get(index);if(!Bukkit.isOwnedByCurrentRegion(drop)||!drop.isValid()||!drop.getItemStack().equals(expected.get(index)))return false;}return true;}
}
