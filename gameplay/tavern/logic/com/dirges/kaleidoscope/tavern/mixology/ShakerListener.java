package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import java.util.*;
import java.util.concurrent.*;

/** One lease per held shaker; contents are decoded again only when native CustomData changes. */
public final class ShakerListener implements Listener,AutoCloseable {
    private static final NamespacedKey TOKEN=new NamespacedKey("kaleidoscope_tavern","shaker_use_token");
    private static final class Use {
        final Player actor;final UUID id,world;final EquipmentSlot hand;final int slot;final Object stack;final String token;
        final com.dirges.kaleidoscope.tavern.cellar.BrewingSettings.Shaker rules;
        final ShakerData.Stamp stamp;final List<ItemStack> ingredients;
        volatile ScheduledTask task;Object data;boolean settling,reported;
        Use(Player actor,EquipmentSlot hand,Object stack,ItemStack item,String token,com.dirges.kaleidoscope.tavern.cellar.BrewingSettings.Shaker rules){this.rules=rules;this.actor=actor;id=actor.getUniqueId();world=actor.getWorld().getUID();this.hand=hand;slot=hand==EquipmentSlot.HAND?actor.getInventory().getHeldItemSlot():40;this.stack=stack;this.token=token;stamp=ShakerData.stamp(item);ingredients=ShakerData.ingredients(item);}
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final long activation;
    private final Object customData = net.momirealms.craftengine.bukkit.item.DataComponentTypes.byId(DataComponentKeys.CUSTOM_DATA);
    private final net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge gameplay = NativeGameplay.bridge();
    private final java.util.function.BiConsumer<Player,Object> nativeUseTick=this::nativeTick;
    private final ConcurrentMap<UUID,Use> uses=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public ShakerListener(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
        activation = plugin.activation();
    }
    public java.util.function.BiConsumer<Player,Object> nativeUseTick(){return enabled()&&!uses.isEmpty()?nativeUseTick:null;}
    private boolean enabled(){return !closed&&plugin.isEnabled()&&plugin.activation()==activation;}
    private static String token(ItemStack item){return item==null||item.isEmpty()||!item.getPersistentDataContainer().has(TOKEN,PersistentDataType.STRING)?null:item.getPersistentDataContainer().get(TOKEN,PersistentDataType.STRING);}
    private Object data(ItemStack item){return ItemStackUtils.wrap(item).getExactComponent(customData);}
    private boolean current(Use use){
        if(!enabled()||uses.get(use.id)!=use||!Bukkit.isOwnedByCurrentRegion(use.actor)||!use.actor.isValid()||!use.actor.getWorld().getUID().equals(use.world))return false;
        Player online=Bukkit.getPlayer(use.id);if(online!=null&&online!=use.actor)return false;
        if(use.hand==EquipmentSlot.HAND&&use.actor.getInventory().getHeldItemSlot()!=use.slot)return false;
        var held=use.actor.getInventory().getItem(use.hand);if(held.getAmount()!=1||ItemStackUtils.unwrap(held)!=use.stack)return false;
        if(!use.actor.hasActiveItem()||use.actor.getActiveItemHand()!=use.hand||ItemStackUtils.unwrap(use.actor.getActiveItem())!=use.stack)return false;
        Object next=data(held);if(next!=use.data){if(!ShakerData.shaker(held)||!use.token.equals(token(held))||!use.stamp.same(ShakerData.stamp(held)))return false;use.data=next;}return true;
    }
    private static ShakerController shaker(BlockBreakEvent event){
        var block=event.getBlock();
        var state=CraftEngineBlocks.getCustomBlockState(block);
        if(state==null||!state.owner().value().id().asString().equals("kaleidoscope_tavern:shaker"))return null;
        var entity=BukkitAdaptor.adapt(block.getWorld()).storageWorld().getBlockEntityAtIfLoaded(new BlockPos(block.getX(),block.getY(),block.getZ()),false);
        return entity==null?null:entity.controller.get(ShakerController.class,0);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void protectAnchor(BlockBreakEvent event){
        var controller=shaker(event);
        if(controller!=null&&controller.blocksDirectBreak(event.getPlayer()))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void drops(BlockBreakEvent event){
        var controller=shaker(event);
        if(controller!=null)controller.suppressDrops(!event.isDropItems()||!controller.furnitureAllowsDrops()||event.getPlayer().getGameMode()==GameMode.CREATIVE);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void begin(PlayerInteractEvent event){
        if(!enabled()||event.getAction()!=org.bukkit.event.block.Action.RIGHT_CLICK_AIR||event.getHand()==null||event.getItem()==null||!ShakerData.shaker(event.getItem())||event.useItemInHand()==Event.Result.DENY)return;
        Player player=event.getPlayer();if(!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==GameMode.SPECTATOR)return;
        var previous=uses.get(player.getUniqueId());if(previous!=null&&previous.actor==player&&player.hasActiveItem()&&current(previous))return;
        if(previous!=null&&previous.actor==player)stop(previous);if(player.hasActiveItem())return;
        ItemStack held=player.getInventory().getItem(event.getHand());
        try{
            if(held.getAmount()!=1){event.setUseItemInHand(Event.Result.DENY);return;}
            if(ShakerData.result(held)!=null){event.setUseItemInHand(Event.Result.DENY);return;}
            var ingredients=ShakerData.ingredients(held);
            var rules = plugin.brewingSettings().shaker();
            if(ingredients.size()<rules.minimumIngredients()){event.setUseItemInHand(Event.Result.DENY);if(!ingredients.isEmpty())player.sendActionBar(rules.minimumIngredients()==3 ? Component.translatable("message.kaleidoscope_tavern.shaker.amount_too_low") : Component.text("至少放入 "+rules.minimumIngredients()+" 份调酒原料"));return;}
            ShakerData.updateUse(held, true);
            String lease=UUID.randomUUID().toString();com.dirges.kaleidoscope.runtime.util.ItemData.edit(held,tags->tags.set(TOKEN,PersistentDataType.STRING,lease));var use=new Use(player,event.getHand(),ItemStackUtils.unwrap(held),held,lease,rules);use.data=data(held);
            Use replaced=null;boolean accepted;synchronized(uses){accepted=enabled();if(accepted)replaced=uses.put(use.id,use);}if(!accepted){repair(player,use);return;}if(replaced!=null)retire(replaced);
            use.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).runAtFixedRate(plugin,task->tick(use),()->retire(use),1,1);if(use.task==null)retire(use);else if(!enabled()||uses.get(use.id)!=use)use.task.cancel();
        }catch(RuntimeException error){event.setUseItemInHand(Event.Result.DENY);var use=uses.get(player.getUniqueId());if(use!=null&&use.actor==player)stop(use);plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot start shaker; original contents retained",error);}
    }
    private void tick(Use use){
        if(uses.get(use.id)!=use){retire(use);return;}
        try{
            if(!current(use)){stop(use);return;}int ticks=use.actor.getActiveItemUsedTime();
            use.actor.sendActionBar(Component.text(Character.toString(0xe000+use.rules.hudTick(ticks))).font(net.kyori.adventure.key.Key.key("kaleidoscope_tavern:shaker_hud")));
        }catch(RuntimeException error){if(!use.reported){use.reported=true;plugin.getLogger().log(java.util.logging.Level.SEVERE,"Shaker use aborted; original contents retained",error);}stop(use);}
    }
    private void nativeTick(Player actor,Object stack){
        if(!enabled()||!Bukkit.isOwnedByCurrentRegion(actor))return;var use=uses.get(actor.getUniqueId());if(use==null||use.actor!=actor||use.stack!=stack)return;
        try{
            if(!current(use)){stop(use);return;}
            if(actor.getActiveItemRemainingTime()%10==0&&!actor.isSilent())actor.getWorld().playSound(actor.getLocation(),"kaleidoscope_tavern:item.shaker.shaking",SoundCategory.PLAYERS,.75f+ThreadLocalRandom.current().nextFloat()*.2f,.8f+ThreadLocalRandom.current().nextFloat()*.2f);
            if(actor.getActiveItemUsedTime()>=use.rules.autoRelease())gameplay.releaseUsingItem(actor);
        }catch(RuntimeException error){if(!use.reported){use.reported=true;plugin.getLogger().log(java.util.logging.Level.SEVERE,"Native shaker use aborted; original contents retained",error);}stop(use);}
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void release(PlayerStopUsingItemEvent event){var use=uses.get(event.getPlayer().getUniqueId());if(use==null||use.actor!=event.getPlayer()||use.settling)return;try{if(current(use)&&ItemStackUtils.unwrap(event.getItem())==use.stack)finish(use,event.getTicksHeldFor());}finally{stop(use);}}
    @EventHandler(priority=EventPriority.LOWEST)
    public void quit(PlayerQuitEvent event){var use=uses.get(event.getPlayer().getUniqueId());if(use==null||use.actor!=event.getPlayer())return;try{if(current(use))finish(use,use.actor.getActiveItemUsedTime());}finally{stop(use);}}
    @EventHandler public void world(PlayerChangedWorldEvent event){var use=uses.get(event.getPlayer().getUniqueId());if(use!=null&&use.actor==event.getPlayer())stop(use);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void death(PlayerDeathEvent event){var use=uses.get(event.getEntity().getUniqueId());if(use!=null&&use.actor==event.getEntity())stop(use);}
    @EventHandler public void removed(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event){if(event.getEntity() instanceof Player player){var use=uses.get(player.getUniqueId());if(use!=null&&use.actor==player)stop(use);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void preventConsumption(PlayerItemConsumeEvent event){if(ShakerData.shaker(event.getItem()))event.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void clear(PlayerSwapHandItemsEvent event){
        var player=event.getPlayer();if(!enabled()||!Bukkit.isOwnedByCurrentRegion(player)||!player.isSneaking()||!ShakerData.shaker(player.getInventory().getItemInMainHand()))return;
        event.setCancelled(true);clearHeld(player);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void clearAir(PlayerInteractEvent event){
        if(event.getAction()!=org.bukkit.event.block.Action.LEFT_CLICK_AIR||event.getHand()!=EquipmentSlot.HAND||event.useItemInHand()==Event.Result.DENY)return;
        var player=event.getPlayer();
        if(!enabled()||!Bukkit.isOwnedByCurrentRegion(player)||!player.isSneaking())return;
        var held=player.getInventory().getItemInMainHand();
        if(ShakerData.shaker(held)&&!ShakerData.ingredients(held).isEmpty())clearHeld(player);
    }
    private void clearHeld(Player player){
        var held=player.getInventory().getItemInMainHand();var use=uses.get(player.getUniqueId());if(use!=null&&use.actor==player&&use.hand==EquipmentSlot.HAND)stop(use);
        if(player.hasActiveItem()&&ItemStackUtils.unwrap(player.getActiveItem())==ItemStackUtils.unwrap(held))player.clearActiveItem();ShakerData.write(held,List.of(),null,plugin.cocktailIngredients(), plugin.brewingSettings().shaker().minimumIngredients());com.dirges.kaleidoscope.runtime.util.ItemData.edit(held,tags->tags.remove(TOKEN));player.getWorld().playSound(player.getLocation(),"minecraft:item.bottle.fill",SoundCategory.PLAYERS,1,1);
    }
    private void finish(Use use,int ticks){
        if(use.settling||!current(use))return;var outcome=MixologyRules.result(ticks,use.rules);if(outcome==MixologyRules.Result.NONE)return;use.settling=true;
        try{
            String id=outcome==MixologyRules.Result.MYSTERY?"kaleidoscope_tavern:mystery_cocktail":"kaleidoscope_tavern:signature_cocktail";int amount=1;
            if(outcome==MixologyRules.Result.RECIPE){var recipe=plugin.recipes().match("shaker",use.ingredients.stream().map(Items::id).toList());if(recipe!=null){id=recipe.result();amount=recipe.count();}}
            if(amount!=1)throw new IllegalArgumentException("A shaker recipe must produce one cocktail");var result=Items.create(id,1);if(result==null){plugin.getLogger().warning("Missing CE cocktail "+id+"; retaining shaker ingredients");return;}
            CocktailData.rememberMultiplier(result, use.rules.durationMultiplier());
            if(!current(use))return;var held=use.actor.getInventory().getItem(use.hand).clone();var prepared=held.clone();ShakerData.write(prepared,use.ingredients,result,plugin.cocktailIngredients(), plugin.brewingSettings().shaker().minimumIngredients());if(!current(use))return;
            if(!PreparedPlayerOutput.replaceHand(use.actor,use.hand,held,prepared,List.of(),plugin,()->current(use),()->enabled()&&uses.get(use.id)==use))return;
            stop(use);if(!use.actor.isSilent())use.actor.getWorld().playSound(use.actor.getLocation(),"kaleidoscope_tavern:item.shaker.end",SoundCategory.PLAYERS,1,1);
        }finally{use.settling=false;}
    }
    private void retire(Use use){synchronized(uses){uses.remove(use.id,use);}if(use.task!=null)use.task.cancel();}
    private void repair(Player player,Use use){
        if(!Bukkit.isOwnedByCurrentRegion(player))return;for(int slot=0;slot<player.getInventory().getSize();slot++){var item=player.getInventory().getItem(slot);if(use.token.equals(token(item)))com.dirges.kaleidoscope.runtime.util.ItemData.edit(item,tags->tags.remove(TOKEN));}
    }
    private void stop(Use use){retire(use);if(Bukkit.isOwnedByCurrentRegion(use.actor))repair(use.actor,use);else{var owner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(owner!=null&&owner.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(use.actor).run(owner,task->repair(use.actor,use),null);}catch(org.bukkit.plugin.IllegalPluginAccessException ignored){/* Stale use tokens are removed before the next use. */}}}
    @Override public void close(){List<Use> retiring;synchronized(uses){if(closed)return;closed=true;retiring=List.copyOf(uses.values());}for(var use:retiring)stop(use);}
}
