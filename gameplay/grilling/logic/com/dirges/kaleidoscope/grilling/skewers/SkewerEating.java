package com.dirges.kaleidoscope.grilling.skewers;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import com.dirges.kaleidoscope.grilling.consumption.GrillingListener;
import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.*;
import org.bukkit.persistence.PersistentDataType;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.CustomModelData;
import com.dirges.kaleidoscope.grilling.grill.GrillAudio;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Bite models are visual; the original commits the entire food once after the 25-tick checkpoint. */
public final class SkewerEating extends RetainingSectionParser implements Listener,AutoCloseable {
    private final GrillingListener listener;
    private final KaleidoscopeGrillingPlugin plugin;
    private static final NamespacedKey TOKEN=new NamespacedKey("kaleidoscope_grilling","eating_token"),BEFORE=new NamespacedKey("kaleidoscope_grilling","eating_before_flags"),ALT=new NamespacedKey("kaleidoscope_grilling","eating_alt");
    private static final class Use {
        final Player actor;final UUID id;final EquipmentSlot hand;final String token=UUID.randomUUID().toString();final SkewerConsumption selected;volatile boolean active;volatile SkewerEatingSound sound;
        final SkewerEatingHud hud;volatile io.papermc.paper.threadedregions.scheduler.ScheduledTask task;boolean reported;
        Use(Player actor,EquipmentSlot hand,SkewerConsumption selected,SkewerEatingHud hud){this.actor=actor;this.id=actor.getUniqueId();this.hand=hand;this.selected=selected;this.hud=hud;}
    }
    private record Definition(SkewerConsumption animation,SkewerEatingHud.Definition hud){ }
    private final Map<String,Definition> pending=new HashMap<>();
    private final java.util.concurrent.atomic.AtomicBoolean missingPackWarning=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile Map<String,Definition> profiles=Map.of();
    boolean hasVanillaProfile(ItemStack stack){
        return profiles.containsKey(stack.getType().getKey().toString());
    }
    private final ConcurrentMap<UUID,Use> using=new ConcurrentHashMap<>();
    private final ConcurrentMap<String,Use> tokens=new ConcurrentHashMap<>();
    private final Set<UUID> preparing=ConcurrentHashMap.newKeySet();
    private volatile ConcurrentMap<UUID,Integer> clock;
    private final ConcurrentMap<UUID,LivingEntity> trackedActors=new ConcurrentHashMap<>();
    private GrillAudio.Binding soundPackets;
    private NativeSkewerSound soundHooks;
    private final LoadingStage stage=new LoadingStage("grilling eating profiles");
    private boolean failed;
    private volatile boolean closed;
    private final java.util.concurrent.atomic.AtomicBoolean externalSnapshotWarning=new java.util.concurrent.atomic.AtomicBoolean();
    public SkewerEating(KaleidoscopeGrillingPlugin plugin, GrillingListener listener) { this.plugin = plugin; this.listener = listener; }
    public boolean animationsEnabled(){return plugin.getConfig().getBoolean("skewers.eating-animations",true);}
    @Override public Key type(){return Key.of("kaleidoscope_grilling:skewer_eating");}
    public boolean animatedRecipe(ItemStack recorded){
        if(!animationsEnabled())return false;
        var definition=profiles.get(Items.id(recorded));if(definition==null||definition.hud.ready().size()<=1)return false;
        if(definition.hud.custom().isEmpty())return true;var hud=recipeHud(recorded);return hud!=null&&hud.frames()>1;
    }
    public SkewerEatingHud recipeHud(ItemStack recorded){
        if(!animationsEnabled())return null;
        var definition=profiles.get(Items.id(recorded));if(definition==null)return null;var stack=recorded.clone();plugin.skewerVisuals().refresh(stack);
        var data=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CUSTOM_MODEL_DATA);int state=data!=null&&data.floats().size()>1?data.floats().get(1).intValue():-1;
        var colors=data!=null&&data.colors().size()>=111?data.colors().subList(96,111).stream().map(org.bukkit.Color::asRGB).toList():List.<Integer>of();
        return new SkewerEatingHud(definition.hud,state,colors);
    }
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending.size();}
    @Override public void preProcess(){pending.clear();failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){pending.put(id.asString(),new Definition(SkewerConsumption.valueOf(data.getNonNullString("profile")),SkewerEatingHud.Definition.parse(data.getSection("hud"))));}
    @Override public void postProcess(){if(!failed)profiles=Map.copyOf(pending);else plugin.getLogger().warning("Eating profile reload failed; retaining previous profiles.");}
    /** Remove derived external consumable fields as soon as a CE profile is removed. */
    @EventHandler(priority=EventPriority.MONITOR)
    public void resourcesReloaded(ServerResourcesReloadedEvent event){
        if(closed||failed||net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading())return;
        restoreTracked();
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void craftEngineReloaded(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event){
        if(closed||failed)return;
        restoreTracked();
    }
    private void restoreTracked(){
        for(Player player:plugin.getServer().getOnlinePlayers())reloadEntity(player);
        for(LivingEntity actor:trackedActors.values())if(!(actor instanceof Player))reloadEntity(actor);
    }
    private void reloadEntity(LivingEntity actor){
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).runDelayed(plugin,task->{
            if(closed||!actor.isValid()||!Bukkit.isOwnedByCurrentRegion(actor))return;
            if(actor instanceof Player player){var inventory=player.getInventory();for(int slot=0;slot<inventory.getSize();slot++)hydrate(inventory.getItem(slot));}
            else if(actor.getEquipment()!=null){var equipment=actor.getEquipment();var main=equipment.getItemInMainHand();if(hydrate(main))equipment.setItemInMainHand(main);var off=equipment.getItemInOffHand();if(hydrate(off))equipment.setItemInOffHand(off);}
        },null,1L);
    }
    public void bindClock(ConcurrentMap<UUID,Integer> clock){this.clock=clock;}
    public void installSounds(){soundPackets=GrillAudio.bind();soundHooks=new NativeSkewerSound(error->plugin.getLogger().log(java.util.logging.Level.SEVERE,"Skewer sound callback failed",error));}
    private static String token(ItemStack stack){return stack==null||stack.isEmpty()?null:stack.getPersistentDataContainer().get(TOKEN,PersistentDataType.STRING);}
    public String itemToken(ItemStack stack){return token(stack);}
    public boolean live(ItemStack stack,Inventory inventory,int slot){var state=tokens.get(Objects.toString(token(stack),""));return state!=null&&state.active&&inventory instanceof PlayerInventory player&&player.getHolder()==state.actor&&slot==(state.hand==EquipmentSlot.HAND?player.getHeldItemSlot():40);}
    public boolean repair(ItemStack stack){
        if(token(stack)==null)return false;
        int before=stack.getPersistentDataContainer().getOrDefault(BEFORE,PersistentDataType.INTEGER,-1);boolean expected=stack.getPersistentDataContainer().getOrDefault(ALT,PersistentDataType.BYTE,(byte)0)!=0;
        var data=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CUSTOM_MODEL_DATA);
        var flags=data==null?null:SkewerConsumption.restoreFlags(data.flags(),before,expected);
        if(flags!=null){
            if((before&4)==0&&flags.isEmpty()&&data.floats().isEmpty()&&data.strings().isEmpty()&&data.colors().isEmpty())com.dirges.kaleidoscope.runtime.item.component.Components.unset(stack,DataComponentTypes.CUSTOM_MODEL_DATA);
            else com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.CUSTOM_MODEL_DATA,CustomModelData.customModelData().addFloats(data.floats()).addStrings(data.strings()).addColors(data.colors()).addFlags(flags).build());
        }
        com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,tags->{tags.remove(TOKEN);tags.remove(BEFORE);tags.remove(ALT);});return true;
    }
    public boolean hydrate(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;boolean changed=repair(stack);String id=Items.id(stack);var definition=profiles.get(id);
        if(definition==null||closed){try{return ExternalEatingComponents.restore(stack)|changed;}catch(IllegalArgumentException invalid){reportExternalSnapshot(invalid);return changed;}}
        var profile=definition.animation;
        boolean intrinsic=intrinsic(id);var food=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.FOOD);
        boolean full=plugin.getConfig().getBoolean("skewers.allow-full-hunger",true)||id.equals("kaleidoscope_grilling:ordinary_skewer");
        if(intrinsic&&food!=null&&food.canAlwaysEat()!=full){com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.FOOD,food.toBuilder().canAlwaysEat(full).build());changed=true;}
        boolean animations=animationsEnabled();var current=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CONSUMABLE);
        if(current!=null){
            boolean duration=!intrinsic||current.consumeSeconds()==1.25f||current.consumeSeconds()==1.6f||current.consumeSeconds()==profile.ticks/20f;
            String previousSound=current.sound().asString();boolean sound=previousSound.equals("minecraft:entity.generic.eat")||previousSound.equals("minecraft:intentionally_empty");
            float seconds=animations?profile.ticks/20f:1.25f;
            String cue=animations?"minecraft:intentionally_empty":"minecraft:entity.generic.eat";
            if(duration&&current.consumeSeconds()!=seconds||sound&&!previousSound.equals(cue)||duration&&sound&&current.hasConsumeParticles()==animations){
                var next=current.toBuilder();if(duration)next.consumeSeconds(seconds);if(sound)next.sound(net.kyori.adventure.key.Key.key(cue));if(duration&&sound)next.hasConsumeParticles(!animations);
                var updated=next.build();if(!intrinsic)try{ExternalEatingComponents.record(stack,current,updated);}catch(IllegalArgumentException invalid){reportExternalSnapshot(invalid);return changed;}
                com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.CONSUMABLE,updated);changed=true;
            }
        }
        if(intrinsic){var model=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CUSTOM_MODEL_DATA);var flags=model==null?List.<Boolean>of():model.flags();
            if(flags.size()<2||flags.get(1)==animations){var updated=new ArrayList<>(flags);while(updated.size()<2)updated.add(false);updated.set(1,!animations);var next=CustomModelData.customModelData().addFlags(updated);if(model!=null)next.addFloats(model.floats()).addStrings(model.strings()).addColors(model.colors());com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.CUSTOM_MODEL_DATA,next.build());changed=true;}
        }
        return changed;
    }
    private void reportExternalSnapshot(IllegalArgumentException invalid){if(externalSnapshotWarning.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid external eating snapshot; original item retained",invalid);}
    public boolean prepare(LivingEntity actor,String hand,boolean force,boolean wasUsing){
        trackedActors.put(actor.getUniqueId(),actor);
        if(closed||!Bukkit.isOwnedByCurrentRegion(actor)||wasUsing&&!force)return false;
        if(!(actor instanceof Player player)){var equipment=actor.getEquipment();if(equipment!=null){var slot=hand.equals("MAIN_HAND")?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;var held=equipment.getItem(slot);if(hydrate(held))equipment.setItem(slot,held);}return false;}
        if(!preparing.add(player.getUniqueId()))return true;
        try{return prepareOwned(player,hand,wasUsing);}finally{preparing.remove(player.getUniqueId());}
    }
    private boolean prepareOwned(Player player,String hand,boolean wasUsing){
        stop(player,wasUsing);var slot=hand.equals("MAIN_HAND")?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;var held=player.getInventory().getItem(slot);hydrate(held);
        if(!animationsEnabled())return false;
        String id=Items.id(held);var definition=profiles.get(id);if(definition==null||held.isEmpty()||com.dirges.kaleidoscope.runtime.item.component.Components.get(held,DataComponentTypes.CONSUMABLE)==null)return false;var profile=definition.animation;boolean intrinsic=intrinsic(id);
        plugin.skewerVisuals().refresh(held);var visual=com.dirges.kaleidoscope.runtime.item.component.Components.get(held,DataComponentTypes.CUSTOM_MODEL_DATA);
        int gui=visual!=null&&visual.floats().size()>1?visual.floats().get(1).intValue():-1;
        var colors=visual!=null&&visual.colors().size()>=111?visual.colors().subList(96,111).stream().map(org.bukkit.Color::asRGB).toList():List.<Integer>of();
        var selected=intrinsic&&profile==SkewerConsumption.THREE_RANDOM?profile.choose(ThreadLocalRandom.current().nextBoolean()):profile;var state=new Use(player,slot,selected,new SkewerEatingHud(definition.hud,gui,colors));var prepared=held.clone();int before=-1;
        if(intrinsic&&profile==SkewerConsumption.THREE_RANDOM){
            var data=com.dirges.kaleidoscope.runtime.item.component.Components.get(prepared,DataComponentTypes.CUSTOM_MODEL_DATA);var flags=new ArrayList<>(data==null?List.<Boolean>of():data.flags());before=(data==null?0:4)+(flags.isEmpty()?0:flags.getFirst()?2:1);
            if(flags.isEmpty())flags.add(selected==SkewerConsumption.THREE_ALT);else flags.set(0,selected==SkewerConsumption.THREE_ALT);
            var builder=CustomModelData.customModelData().addFlags(flags);if(data!=null)builder.addFloats(data.floats()).addStrings(data.strings()).addColors(data.colors());com.dirges.kaleidoscope.runtime.item.component.Components.set(prepared,DataComponentTypes.CUSTOM_MODEL_DATA,builder.build());
        }
        int original=before;com.dirges.kaleidoscope.runtime.util.ItemData.edit(prepared,tags->{tags.set(TOKEN,PersistentDataType.STRING,state.token);tags.set(BEFORE,PersistentDataType.INTEGER,original);tags.set(ALT,PersistentDataType.BYTE,(byte)(selected==SkewerConsumption.THREE_ALT?1:0));});
        if(closed)return true;
        if(intrinsic&&held.getAmount()>1){if(!SkewerServing.start(player,slot,prepared,plugin)){return true;}}
        else held.setItemMeta(prepared.getItemMeta());
        Use replaced=null;synchronized(using){if(!closed){replaced=using.put(state.id,state);tokens.put(state.token,state);}}
        if(replaced!=null)retired(replaced);
        if(closed){stop(player);var current=player.getInventory().getItem(slot);if(state.token.equals(token(current)))repair(current);}return closed;
    }
    private static final String BITE_CHANNEL="dirges_kaleidoscope:skewer_eating/v1";
    private void animate(Use state,int ticks){
        if(!Bukkit.isOwnedByCurrentRegion(state.actor) || !state.actor.isOnline())return;
        var data=java.nio.ByteBuffer.allocate(25).putInt(state.actor.getEntityId())
                .putLong(state.id.getMostSignificantBits()).putLong(state.id.getLeastSignificantBits())
                .putInt(ticks).put((byte)(state.hand==EquipmentSlot.OFF_HAND?1:0)).array();
        var packet=new net.kaleidoscope.lib.api.client.ClientPayload(BITE_CHANNEL,data);
        cue(state.actor,packet);
        for(var viewer:state.actor.getTrackedBy())if(viewer!=state.actor)cue(viewer,packet);
    }
    private void cue(Player viewer,net.kaleidoscope.lib.api.client.ClientPayload packet){
        if(ClientProtocol.supports(viewer.getListeningPluginChannels(), BITE_CHANNEL))
            net.kaleidoscope.lib.api.client.ClientPayloads.send(plugin,viewer,packet);
    }
    public int started(LivingEntity actor,int baseTicks){
        if(!animationsEnabled()){stop(actor);return 0;}
        var state=using.get(actor.getUniqueId());if(state==null||state.actor!=actor)return 0;if(closed){stop(actor);return 0;}
        if(!actor.hasActiveItem()||!state.token.equals(token(actor.getActiveItem()))){stop(actor);return 0;}
        int ticks=Math.min(baseTicks,state.selected.ticks);if(ticks<=0){stop(actor);return 0;}
        synchronized(using){if(closed||using.get(state.id)!=state||state.active)return 0;state.active=true;if(clock!=null){if(baseTicks==ticks)clock.remove(state.id);else clock.put(state.id,baseTicks-ticks);}}
        var consumable=com.dirges.kaleidoscope.runtime.item.component.Components.get(actor.getActiveItem(),DataComponentTypes.CONSUMABLE);
        if(soundHooks!=null&&consumable!=null&&consumable.sound().asString().equals("minecraft:intentionally_empty"))try{
            state.sound=new SkewerEatingSound(plugin,state.actor,state.selected,soundPackets,soundHooks);
        }catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.SEVERE,"Cannot start skewer eating sound",error);}
        if(closed){if(clock!=null)clock.remove(actor.getUniqueId());stop(actor);if(state.sound!=null)state.sound.close();return 0;}
        try{state.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).runAtFixedRate(plugin,task->{
            if(using.get(state.id)!=state){retired(state);task.cancel();return;}
            if(closed||!state.active||!actor.hasActiveItem()||!state.token.equals(token(actor.getActiveItem()))){stop(actor);task.cancel();return;}
            if(!animationsEnabled()){actor.clearActiveItem();stop(actor);task.cancel();return;}
            try{if(state.sound!=null)state.sound.tick();}catch(RuntimeException error){if(state.sound!=null)state.sound.close();state.sound=null;if(!state.reported){state.reported=true;plugin.getLogger().log(java.util.logging.Level.SEVERE,"Skewer sound presentation failed; food use continues",error);}}
            try{state.actor.sendActionBar(state.hud.render(actor.getActiveItemUsedTime(),state.selected.ticks,actor.getWorld().getGameTime()));}
            catch(RuntimeException error){if(!state.reported){state.reported=true;plugin.getLogger().log(java.util.logging.Level.SEVERE,"Skewer use presentation failed; food use continues",error);}}
        },()->retired(state),1,1);}catch(org.bukkit.plugin.IllegalPluginAccessException disabled){if(!closed)throw disabled;return 0;}
        if(state.task==null)retired(state);else if(!state.active||closed)state.task.cancel();
        else animate(state,ticks);
        return ticks;
    }
    public void beforeRelease(LivingEntity actor){
        if(closed||!animationsEnabled()||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.hasActiveItem()||!checkpoint(actor.getActiveItem(),actor.getActiveItemUsedTime()))return;
        var equipment=actor.getEquipment();if(equipment==null||!Items.id(actor.getActiveItem()).equals(Items.id(equipment.getItem(actor.getActiveItemHand()))))return;
        listener.settle(actor);
    }
    public void finished(LivingEntity actor,Object input,Object result,boolean primary,String original){
        if(!Bukkit.isOwnedByCurrentRegion(actor)||original==null)return;var state=using.get(actor.getUniqueId());if(primary&&state!=null&&state.actor==actor&&state.token.equals(original))stop(actor);
        var before=ItemStackUtils.asCraftMirror(input);if(original.equals(token(before)))repair(before);if(result!=null){var after=ItemStackUtils.asCraftMirror(result);if(original.equals(token(after)))repair(after);}
    }
    public void stop(LivingEntity actor){stop(actor,false);}
    private void stop(LivingEntity actor,boolean restoreClock){
        UUID id=actor.getUniqueId();Use state;boolean active;Integer offset;
        synchronized(using){state=using.get(id);if(state==null||state.actor!=actor||!using.remove(id,state))return;active=state.active;state.active=false;tokens.remove(state.token,state);offset=clock==null?null:clock.remove(id);}
        if(state.task!=null)state.task.cancel();
        if(state.sound!=null)state.sound.close();
        if(active)animate(state,0);
        Runnable restore=()->{var held=state.actor.getInventory().getItem(state.hand);if(state.token.equals(token(held))){if(restoreClock&&active&&offset!=null&&state.actor.hasActiveItem())state.actor.setActiveItemRemainingTime(state.actor.getActiveItemRemainingTime()+offset);repair(held);}};
        if(Bukkit.isOwnedByCurrentRegion(actor))restore.run();else{var owner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(owner!=null&&owner.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(owner,task->restore.run(),null);}catch(org.bukkit.plugin.IllegalPluginAccessException stopping){/* Persistent markers are repaired on the next enable if CE is already stopping. */}}
    }
    private void retired(Use state){synchronized(using){state.active=false;tokens.remove(state.token,state);if(using.remove(state.id,state)&&clock!=null)clock.remove(state.id);}if(state.task!=null)state.task.cancel();if(state.sound!=null)state.sound.close();}
    @Override public void close(){List<Use> retiring;synchronized(using){if(closed)return;closed=true;retiring=List.copyOf(using.values());}try{for(var state:retiring)stop(state.actor,true);}finally{trackedActors.clear();if(soundHooks!=null){soundHooks.close();soundHooks=null;}}}
    public static boolean animated(ItemStack item) {
        return intrinsic(Items.id(item));
    }
    private static boolean intrinsic(String id){
        return id.startsWith("kaleidoscope_grilling:") && (id.endsWith("_skewer") || id.equals("kaleidoscope_grilling:dark_grilling"))
                && !id.endsWith(":unfinished_skewer") && !id.endsWith(":secret_skewer_stick");
    }
    private boolean configured(ItemStack item){return item!=null&&!item.isEmpty()&&profiles.containsKey(Items.id(item));}
    private boolean checkpoint(ItemStack item,int used){if(item==null||item.isEmpty())return false;String id=Items.id(item);return profiles.containsKey(id)&&used+(intrinsic(id)?1:0)>=25;}
    @EventHandler(priority = EventPriority.HIGHEST)
    public void begin(PlayerInteractEvent event) {
        if (!configured(event.getItem()) || event.useItemInHand() == Event.Result.DENY) return;
        if(event.getHand()!=null){var held=event.getPlayer().getInventory().getItem(event.getHand());if(!event.getPlayer().hasActiveItem())hydrate(held);plugin.skewerVisuals().refresh(held);}
        if (animated(event.getItem()) && event.getPlayer().isSneaking()) event.setUseItemInHand(Event.Result.DENY);
        if (SkewerData.secret(event.getItem()) && SkewerData.raw(event.getItem()).size() != 3) event.setUseItemInHand(Event.Result.DENY);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void validate(PlayerItemConsumeEvent event) {
        if (SkewerData.secret(event.getItem()) && SkewerData.raw(event.getItem()).size() != 3) event.setCancelled(true);
        if (Items.id(event.getItem()).equals("kaleidoscope_grilling:ordinary_skewer") && !plugin.effects().cursedSkewerSupported()) {
            event.setCancelled(true);
            if (missingPackWarning.compareAndSet(false,true)) plugin.getLogger().warning("Missing grilling datapack for ordinary_skewer; use cancelled.");
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void release(PlayerStopUsingItemEvent event) {
        if (animationsEnabled() && checkpoint(event.getItem(),event.getTicksHeldFor())) settle(event.getPlayer());
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void quit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        try{if (animationsEnabled() && player.hasActiveItem() && checkpoint(player.getActiveItem(),player.getActiveItemUsedTime())) settle(player);}finally{stop(player);}
    }
    @EventHandler public void removed(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event){if(event.getEntity() instanceof LivingEntity actor){trackedActors.remove(actor.getUniqueId());if(actor instanceof Player player)stop(player);}}
    private void settle(Player player) {
        listener.settle(player);
    }
}
