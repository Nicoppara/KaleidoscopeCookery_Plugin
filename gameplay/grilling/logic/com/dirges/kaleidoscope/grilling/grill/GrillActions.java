package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.network.*;
import com.dirges.kaleidoscope.runtime.item.NetworkItemProcessor;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** A bounded presentation lease, driven by the existing owner tick rather than a new task. */
public final class GrillActions implements NetworkItemProcessor,AutoCloseable {
    // CE's priority-0 common processor must obfuscate the companion ID after this projection.
    static final int PRIORITY=-10;
    private static final Key ID=Key.of("kaleidoscope_grilling:grill_actions"),DATA=Key.minecraft("custom_data"),MODEL=Key.minecraft("item_model");
    private static final NamespacedKey TOKEN=new NamespacedKey("kaleidoscope_grilling","grill_action_token"),TICK=new NamespacedKey("kaleidoscope_grilling","grill_action_tick");
    private static final class Use {
        final Player actor;final EquipmentSlot hand;final int selected,started;final UUID world;final String token=UUID.randomUUID().toString(),kind;final long generation,activation;
        volatile boolean active=true;volatile String frame;ItemStack snapshot;
        Use(Player actor,EquipmentSlot hand,String kind,KaleidoscopeGrillingPlugin plugin){this.actor=actor;this.hand=hand;this.kind=kind;selected=actor.getInventory().getHeldItemSlot();started=actor.getTicksLived();world=actor.getWorld().getUID();generation=plugin.contentGeneration();activation=plugin.activation();frame=GrillAnimation.frame(kind,0);}
    }
    private final KaleidoscopeGrillingPlugin plugin;
    private final Map<UUID,Use> users=new ConcurrentHashMap<>();
    private final Map<String,Use> tokens=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile Set<String> modelKeys=Set.of();
    private AutoCloseable networkRegistration;
    private volatile boolean closed;
    public GrillActions(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;networkRegistration=register(plugin,ID,PRIORITY);}
    public void start(Player player,EquipmentSlot hand,String kind,ItemStack expected){
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player)||hand!=EquipmentSlot.HAND&&hand!=EquipmentSlot.OFF_HAND)return;
        GrillAnimation.duration(kind);if(!expected.equals(player.getInventory().getItem(hand)))return;stop(player);ItemStack held=player.getInventory().getItem(hand);if(held.isEmpty())return;repair(held);
        var use=new Use(player,hand,kind,plugin);
        synchronized(users){
            if(closed)return;users.put(player.getUniqueId(),use);tokens.put(use.token,use);
            try{com.dirges.kaleidoscope.runtime.util.ItemData.edit(held,tags->{tags.set(TOKEN,PersistentDataType.STRING,use.token);tags.set(TICK,PersistentDataType.INTEGER,0);});use.snapshot=held.clone();}
            catch(RuntimeException failure){stop(player);report(failure);}
        }
    }
    public void tick(Player player){
        Use use=users.get(player.getUniqueId());if(use==null||use.actor!=player)return;
        try{tick(player,use);}catch(RuntimeException failure){stop(player);report(failure);}
    }
    private void tick(Player player,Use use){
        if(!Bukkit.isOwnedByCurrentRegion(player)){stop(player);return;}
        int tick=player.getTicksLived()-use.started;ItemStack held=player.getInventory().getItem(use.hand);
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player)||Bukkit.getPlayer(player.getUniqueId())!=player||player.isDead()||player.getInventory().getHeldItemSlot()!=use.selected||!player.getWorld().getUID().equals(use.world)
                ||plugin.activation()!=use.activation||plugin.contentGeneration()!=use.generation||CraftEngine.instance().isReloading()||tick<0||tick>=GrillAnimation.duration(use.kind)||!held.equals(use.snapshot)){stop(player);return;}
        String frame=GrillAnimation.frame(use.kind,tick);if(frame.equals(use.frame))return;
        synchronized(users){if(closed||!use.active||users.get(player.getUniqueId())!=use)return;use.frame=frame;com.dirges.kaleidoscope.runtime.util.ItemData.edit(held,tags->tags.set(TICK,PersistentDataType.INTEGER,tick));use.snapshot=held.clone();}
    }
    public boolean repair(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;String token=stack.getPersistentDataContainer().get(TOKEN,PersistentDataType.STRING);if(token==null)return false;var use=tokens.get(token);if(!closed&&use!=null&&use.active)return false;
        com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,tags->{tags.remove(TOKEN);tags.remove(TICK);});return true;
    }
    public void stop(Player player){
        Use use=users.get(player.getUniqueId());if(use==null||use.actor!=player||!users.remove(player.getUniqueId(),use))return;use.active=false;tokens.remove(use.token,use);
        clean(player,use.token);
    }
    private void clean(Player player,String token){try{if(Bukkit.isOwnedByCurrentRegion(player))for(int slot=0;slot<41;slot++){var item=player.getInventory().getItem(slot);if(item!=null&&token.equals(item.getPersistentDataContainer().get(TOKEN,PersistentDataType.STRING)))repair(item);}}catch(RuntimeException failure){report(failure);}}
    private void report(Throwable failure){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Grill action presentation failed; food and tools retained",failure);}
    @Override public void apply(ItemBuildContext context){if(context instanceof NetworkItemBuildContext network)applyNetworkItem(network,null);}
    @Override public boolean applyNetworkItem(NetworkItemBuildContext context,NetworkItemData data){
        try{return project(context,data);}catch(RuntimeException|LinkageError failure){report(failure);return false;}
    }
    private boolean project(NetworkItemBuildContext context,NetworkItemData data){
        if(closed||(data==null?ItemPacketSource.GENERIC:data.source())!=ItemPacketSource.CONTAINER&&(data==null?ItemPacketSource.GENERIC:data.source())!=ItemPacketSource.SET_EQUIPMENT&&(data==null?ItemPacketSource.GENERIC:data.source())!=ItemPacketSource.GENERIC)return false;
        Object token=context.item().getTagAsJava("PublicBukkitValues",TOKEN.asString());if(!(token instanceof String value))return false;Use use=tokens.get(value);if(use==null||!use.active)return false;
        String model=context.item().itemModel().orElse(null);if(model==null||!modelKeys.contains(model))return false;
        if(data!=null){data.saveComponentPatch(DATA);data.saveComponentPatch(MODEL);}Item copy=context.item().copy();copy.itemModel(GrillAnimation.companion(model));copy.setTag(use.frame,"PublicBukkitValues",GrillAnimation.MARKER);copy.setTag((byte)1,"PublicBukkitValues",GrillAnimation.ACTIVE);if(!use.active)return false;context.setItem(copy);return true;
    }
    public void prepareModels(java.nio.file.Path root)throws java.io.IOException{var keys=GrillAnimation.apply(root,models());if(!closed)modelKeys=keys;}
    private Map<String,Boolean> models(){
        var result=new HashMap<String,Boolean>();for(String id:List.of("kaleidoscope_grilling:oil_pot","kaleidoscope_grilling:oil_pot_empty","kaleidoscopecookery:oil_pot","kaleidoscopecookery:oil_pot_empty","kaleidoscope_grilling:special_seasoning")){
            Item item=Item.byId(Key.of(id));if(item!=null&&!item.isEmpty())com.dirges.kaleidoscope.runtime.util.ClientItemModels.resolve(item).ifPresent(model->result.put(model,id.endsWith("seasoning")));
        }for(var type:com.dirges.kaleidoscope.grilling.pantry.OilPotState.Type.values()){var profile=plugin.oils().get(type);if(profile!=null)result.put(profile.heldModel(),false);}return Map.copyOf(result);
    }
    @Override public void close(){
        List<Use> retiring;synchronized(users){if(closed)return;closed=true;retiring=List.copyOf(users.values());for(var use:retiring)use.active=false;tokens.clear();users.clear();}closeNetwork();
        for(var use:retiring){if(Bukkit.isOwnedByCurrentRegion(use.actor))clean(use.actor,use.token);else{var owner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(owner!=null&&owner.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(use.actor).run(owner,task->clean(use.actor,use.token),null);}catch(org.bukkit.plugin.IllegalPluginAccessException ignored){ }}}
    }
    private void closeNetwork(){try{if(networkRegistration!=null)networkRegistration.close();}catch(Exception failure){throw new IllegalStateException("Cannot remove network projection",failure);}finally{networkRegistration=null;}}

}
