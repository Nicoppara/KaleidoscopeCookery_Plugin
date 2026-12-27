package com.dirges.kaleidoscope.grilling.milestones;

import com.dirges.kaleidoscope.runtime.plugin.StagedSectionParser;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.grilling.rack.RackStackTransfers;
import com.dirges.kaleidoscope.runtime.recipe.PlayerStoragePlan;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Reuses player maintenance; no extra player timers or offline-time credit. */
public final class WeddingCandy extends StagedSectionParser implements AutoCloseable {
    private static final String NS="kaleidoscope_grilling",ID=NS+":wedding_candy";
    private static final NamespacedKey TRACKING=new NamespacedKey(NS,"wedding_candy_tracking_date"),SECONDS=new NamespacedKey(NS,"wedding_candy_play_seconds"),CLAIMED=new NamespacedKey(NS,"wedding_candy_claimed_date");
    private record Profile(CandySharingWindow.Window window,String reward){ }
    private record Today(Profile profile,long second,LocalDate date){ }
    private record Visit(Player actor,int tick){ }
    private final KaleidoscopeGrillingPlugin plugin;
    private final Map<UUID,Visit> visits=new ConcurrentHashMap<>();
    private final Set<UUID> delivering=ConcurrentHashMap.newKeySet();
    private volatile Profile profile;
    private volatile Today today;
    private Profile pending;
    private boolean failed;
    private volatile boolean closed;
    public WeddingCandy(KaleidoscopeGrillingPlugin plugin){
        super(ID, "grilling wedding candy event", LoadingStages.ITEM);
        this.plugin=plugin;}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){
        if(!id.equals(type())||pending!=null)throw new IllegalArgumentException("Expected one wedding candy event profile");
        String reward=data.getNonNullIdentifier("reward").asString();
        pending=new Profile(new CandySharingWindow.Window(LocalDate.parse(data.getNonEmptyString("start_date")),LocalDate.parse(data.getNonEmptyString("end_date")),ZoneId.of(data.getNonEmptyString("time_zone"))),reward);
    }
    @Override public void postProcess(){if(!failed){profile=pending;today=null;}else plugin.getLogger().warning("Wedding candy configuration failed; retaining previous event profile.");}
    private boolean active(Player player,Profile expected){return !closed&&plugin.isEnabled()&&profile==expected&&!CraftEngine.instance().isReloading()&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==player;}
    private LocalDate date(Profile config){long second=Instant.now().getEpochSecond();Today cached=today;if(cached!=null&&cached.profile==config&&cached.second==second)return cached.date;LocalDate date=Instant.ofEpochSecond(second).atZone(config.window.zone()).toLocalDate();today=new Today(config,second,date);return date;}
    private static CandySharingWindow.Progress read(Player player){var data=player.getPersistentDataContainer();return new CandySharingWindow.Progress(data.getOrDefault(TRACKING,PersistentDataType.STRING,""),Math.max(0,data.getOrDefault(SECONDS,PersistentDataType.INTEGER,0)),data.getOrDefault(CLAIMED,PersistentDataType.STRING,""));}
    private static void write(Player player,CandySharingWindow.Progress state){var data=player.getPersistentDataContainer();data.set(TRACKING,PersistentDataType.STRING,state.tracking());data.set(SECONDS,PersistentDataType.INTEGER,state.seconds());data.set(CLAIMED,PersistentDataType.STRING,state.claimed());}
    public void tick(Player player){
        Profile config=profile;if(config==null||!active(player,config)||player.getTicksLived()%20!=0)return;LocalDate day=date(config);if(!config.window.active(day))return;
        UUID id=player.getUniqueId();Visit before=visits.put(id,new Visit(player,player.getTicksLived()));if(before!=null&&before.actor==player&&before.tick==player.getTicksLived()||!delivering.add(id))return;
        try{
            var old=read(player);var state=config.window.second(day,old);if(state==old)return;write(player,state);
            if(config.window.due(day,state))deliver(player,config,day,state);
        }catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Wedding candy event failed; completed rewards remain claimed, uncommitted rewards remain claimable",error);}
        finally{delivering.remove(id);}
    }
    private static List<ItemStack> inventory(Player player){var result=new ArrayList<ItemStack>(37);for(var item:player.getInventory().getStorageContents())result.add(item==null?ItemStack.empty():item.clone());result.add(player.getInventory().getItemInOffHand().clone());return result;}
    private static void inventory(Player player,List<ItemStack> items){player.getInventory().setStorageContents(items.subList(0,36).toArray(ItemStack[]::new));player.getInventory().setItemInOffHand(items.get(36));}
    private void deliver(Player player,Profile config,LocalDate day,CandySharingWindow.Progress state){
        var reward=Items.create(config.reward,day.getDayOfMonth());if(reward==null)return;
        var before=inventory(player);int selected=player.getInventory().getHeldItemSlot();var origin=player.getLocation();var plan=PlayerStoragePlan.add(before,selected,reward);
        org.bukkit.entity.Item[] offered={null};boolean committed=false;
        try{
            if(!plan.excess().isEmpty()){
                var dropped=origin.getWorld().dropItem(origin,plan.excess(),item->{offered[0]=item;item.setPickupDelay(40);item.setThrower(player.getUniqueId());});
                if(!active(player,config)||!Bukkit.isOwnedByCurrentRegion(dropped)||!dropped.isValid()||!dropped.getItemStack().equals(plan.excess()))return;
                var event=new PlayerDropItemEvent(player,dropped);if(!event.callEvent()||!Bukkit.isOwnedByCurrentRegion(dropped)||!dropped.isValid()||!dropped.getItemStack().equals(plan.excess()))return;
            }
            if(!active(player,config)||!date(config).equals(day)||!origin.equals(player.getLocation())||selected!=player.getInventory().getHeldItemSlot()||!state.equals(read(player))||!RackStackTransfers.unchanged(before, player.getInventory().getStorageContents(), player.getInventory().getItemInOffHand()))return;
            var claimed=new CandySharingWindow.Progress(state.tracking(),state.seconds(),day.toString());
            try{inventory(player,plan.inventory());write(player,claimed);committed=true;}catch(RuntimeException failure){inventory(player,before);write(player,state);throw failure;}
            player.sendMessage(Component.translatable("message.kaleidoscope_grilling.wedding_candy.received",Component.text(day.getDayOfMonth())));
            plugin.advancements().award(player,"wedding_candy");
        }finally{if(!committed&&offered[0]!=null)remove(offered[0]);}
    }
    private void remove(org.bukkit.entity.Item item){com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup.discard(item,plugin.getLogger());}
    public void departed(Player player){visits.computeIfPresent(player.getUniqueId(),(id,visit)->visit.actor==player?null:visit);}
    @Override public void close(){closed=true;profile=null;today=null;visits.clear();CraftEngine.instance().packManager().unregisterConfigSectionParser(this);}
}
