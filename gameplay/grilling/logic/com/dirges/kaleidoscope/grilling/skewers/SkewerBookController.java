package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SkewerBookController extends FurnitureController {
    private final KaleidoscopeGrillingPlugin plugin;
    private final ItemDisplaySlots display;
    private final BlockPos displayOrigin;
    private static final class Pending {final long generation;volatile io.papermc.paper.threadedregions.scheduler.ScheduledTask task;Pending(long generation){this.generation=generation;}void cancel(){var current=task;if(current!=null)current.cancel();}}
    private record Read(long generation,RecipeBookSupports.Watch watch,long revision,Location origin,BookSupportPhysics.Address address){ }
    private final AtomicReference<Pending> binding=new AtomicReference<>(),queued=new AtomicReference<>();
    private final AtomicReference<Read> reading=new AtomicReference<>();
    private volatile RecipeBookSupports.Watch supportWatch;
    private volatile boolean loaded;
    private final AtomicBoolean interacting=new AtomicBoolean();
    private final AtomicBoolean supportFailureReported=new AtomicBoolean();
    private volatile long lifecycle;
    public SkewerBookController(Furniture furniture, KaleidoscopeGrillingPlugin plugin) {
        super(furniture); this.plugin = plugin;
        var position = furniture.position();
        displayOrigin = new BlockPos((int) Math.floor(position.x), (int) Math.floor(position.y), (int) Math.floor(position.z));
        display = new ItemDisplaySlots(plugin, displayOrigin, 1);
        render();
    }
    private ItemStack book() { var source = furniture.sourceItem(); return source == null ? null : (ItemStack) source.copyWithCount(1).platformItem(); }
    private Location location() { return ((BukkitFurniture) furniture).location(); }
    @Override public void gatherElements(java.util.function.Consumer<FurnitureElement> consumer) { consumer.accept(display); }
    @Override public void onLoad() {
        unwatch();loaded=true;
        display.activate(); render();
        bindSupport(false,1);
    }
    @Override public void onUnload() {loaded=false;unwatch();display.deactivate();}
    @Override public void onVariantChange(FurnitureVariant previous){if(!loaded)return;unwatch();boolean refresh=true;try{if(Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Entity)furniture.metaDataEntity.platformEntity())&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()){display.deactivate();display.activate();render();refresh=false;}}finally{bindSupport(refresh,1);}}
    // CraftEngine 26.12 release invokes onVariantLoad for persisted furniture variants.
    public void onVariantLoad(){onVariantChange(null);}
    @Override public void postRemove(net.momirealms.craftengine.core.entity.player.Player player) { onUnload(); }
    @Override public void loadCustomDataFromItem(net.momirealms.craftengine.core.item.Item item) { render(); }
    private void render() {
        try{
        ItemStack source = book(); if (source == null) {display.publish(List.of());return;}
        ItemStack recorded=SkewerBookData.read(source);
        if (recorded == null) {display.publish(List.of());return;}
        var pos = furniture.position();
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(-pos.yRot));
        var offset = new Vector3f(0, .125f, .3f / 16).rotate(rotation).add(
                (float) (pos.x - displayOrigin.x() - .5), (float) (pos.y - displayOrigin.y() - .5), (float) (pos.z - displayOrigin.z() - .5));
        var model = plugin.skewerVisuals().recipeIcon(recorded);boolean icon=model!=null;
        if (!icon) {rotation.rotateZ((float) Math.toRadians(-55));model=plugin.skewerVisuals().display(recorded);}
        if (model == null) {display.publish(List.of());return;}
        display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(model,
                !icon ? new Vector3f(.5f, .5f, .5f * .1f / 2.75f) : new Vector3f(.48f, .48f, 1), rotation, !icon ? (byte) 8 : (byte) 0, -1), offset)));
        }catch(IllegalArgumentException invalid){display.publish(List.of());}
    }
    @Override public InteractionResult useOnFurniture(FurnitureHitBox hitBox, InteractEntityContext context) { return interact(context); }
    @Override public InteractionResult useWithoutItem(InteractEntityContext context) { return interact(context); }
    private InteractionResult interact(InteractEntityContext context) {
        if(!interacting.compareAndSet(false,true))return InteractionResult.FAIL;
        try{return interactNow(context);}finally{interacting.set(false);}
    }
    private InteractionResult interactNow(InteractEntityContext context) {
        if (!plugin.isEnabled() || context.getPlayer() == null || !furniture.isValid()) return InteractionResult.FAIL;
        long activation=plugin.activation(),content=plugin.contentGeneration(),generation=lifecycle;
        var player = (Player) context.getPlayer().platformPlayer(); var location = location();
        if (!Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(location) || player.getGameMode() == GameMode.SPECTATOR
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, location)) return InteractionResult.FAIL;
        if(!currentContent(activation,content)||!Bukkit.isOwnedByCurrentRegion(player)||!furniture.isValid()||generation!=lifecycle||!Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Entity)furniture.metaDataEntity.platformEntity())||!location.equals(location()))return InteractionResult.FAIL;
        ItemStack source = book(); if (source == null) return InteractionResult.FAIL;
        ItemStack held = (ItemStack) context.getItem().platformItem();
        if (Items.id(held).equals("minecraft:stick")) {
            var hand=context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?org.bukkit.inventory.EquipmentSlot.HAND:org.bukkit.inventory.EquipmentSlot.OFF_HAND;
            return SkewerBookUse.craft(player,hand,source,plugin,()->contextValid(player,location,generation,source,false));
        }
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK,location)) return InteractionResult.FAIL;
        var playerOrigin=player.getLocation();var mode=player.getGameMode();
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK, location)) return InteractionResult.FAIL;
        if(!currentContent(activation,content)||!Bukkit.isOwnedByCurrentRegion(player)||!sameWall(location,generation,source)||!playerOrigin.equals(player.getLocation())||mode!=player.getGameMode())return InteractionResult.FAIL;
        FurnitureBreakEvent event = new FurnitureBreakEvent(player, (BukkitFurniture) furniture);
        Bukkit.getPluginManager().callEvent(event);
        if(event.isCancelled()||!currentContent(activation,content)||!contextValid(player,location,generation,source,true)||!currentContent(activation,content)||!playerOrigin.equals(player.getLocation())||mode!=player.getGameMode())return InteractionResult.FAIL;
        return SkewerBookUse.take(player,source,event.dropItems(),plugin,()->contextValid(player,location,generation,source,true),()->{
            if(!sameWall(location,generation,source))return false;
            var gameplay = NativeGameplay.bridge();
            Object nativeMeta=furniture.metaDataEntity.minecraftEntity();
            try{
                boolean removed=CraftEngineFurniture.remove(furniture,context.getPlayer(),false,false)&&gameplay.wasDiscarded(nativeMeta);
                if(removed&&Bukkit.isOwnedByCurrentRegion(location)){var center=new Location(location.getWorld(),location.getBlockX()+.5,location.getBlockY()+.5,location.getBlockZ()+.5);center.getWorld().playSound(center,"minecraft:entity.item_frame.remove_item",SoundCategory.BLOCKS,.8f,1);}
                return removed;
            }
            catch(RuntimeException failure){if(!gameplay.wasDiscarded(nativeMeta))throw failure;plugin.getLogger().log(java.util.logging.Level.WARNING,"Skewer book was discarded before a CE notification failed; keeping the committed return",failure);return true;}
        });
    }
    private boolean currentContent(long activation,long content){return plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==content&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();}
    private boolean sameWall(Location origin,long generation,ItemStack source){return plugin.isEnabled()&&furniture.isValid()&&generation==lifecycle&&Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Entity)furniture.metaDataEntity.platformEntity())&&origin.equals(location())&&source.equals(book());}
    private boolean contextValid(Player player,Location origin,long generation,ItemStack source,boolean breaking){
        if(!plugin.isEnabled()||net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()||!furniture.isValid()||generation!=lifecycle||!Bukkit.isOwnedByCurrentRegion(player)||!origin.getWorld().isChunkLoaded(origin.getBlockX()>>4,origin.getBlockZ()>>4)||!Bukkit.isOwnedByCurrentRegion(origin))return false;
        if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,origin))return false;
        if(!Bukkit.isOwnedByCurrentRegion(player)||!sameWall(origin,generation,source))return false;
        if(breaking&&!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK,origin))return false;
        if(breaking&&!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK,origin))return false;
        if(!plugin.isEnabled()||!furniture.isValid()||generation!=lifecycle||!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Entity)furniture.metaDataEntity.platformEntity()))return false;
        return sameWall(origin,generation,source);
    }
    private void unwatch(){
        lifecycle++;var watch=supportWatch;supportWatch=null;if(watch!=null)watch.close();var task=binding.getAndSet(null);if(task!=null)task.cancel();task=queued.getAndSet(null);if(task!=null)task.cancel();reading.set(null);supportFailureReported.set(false);
    }
    private void bindSupport(boolean render,long delay){
        if(!loaded||!plugin.isEnabled())return;long generation=lifecycle;var entity=(org.bukkit.entity.Entity)furniture.metaDataEntity.platformEntity();var pending=new Pending(generation);var previous=binding.getAndSet(pending);if(previous!=null)previous.cancel();
        try{
            pending.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).runDelayed(plugin,task->{
                if(!binding.compareAndSet(pending,null)||generation!=lifecycle||!loaded||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(entity)||!furniture.isValid())return;
                try{
                if(net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()||((BukkitFurniture)furniture).isMoving()){bindSupport(render,20);return;}
                if(render){display.deactivate();display.activate();render();}
                var origin=location();var address=BookSupportPhysics.address(origin.getX(),origin.getY(),origin.getZ(),origin.getYaw());
                supportWatch=plugin.bookSupport().subscribe(origin.getWorld(),address,()->requestSupport(entity,generation,0));requestSupport(entity,generation,0);
                }catch(RuntimeException error){reportSupport(error,generation);}
            },()->binding.compareAndSet(pending,null),delay);
            if(pending.task==null||generation!=lifecycle||binding.get()!=pending){binding.compareAndSet(pending,null);pending.cancel();}
        }catch(RuntimeException error){binding.compareAndSet(pending,null);reportSupport(error,generation);}
    }
    private void requestSupport(org.bukkit.entity.Entity entity,long generation,long delay){
        var watch=supportWatch;if(generation!=lifecycle||!loaded||!plugin.isEnabled()||watch==null||!watch.live())return;
        if(delay==0&&Bukkit.isOwnedByCurrentRegion(entity)){try{checkSupport(entity,generation);}catch(RuntimeException error){reportSupport(error,generation);}return;}
        if(queued.get()!=null)return;var pending=new Pending(generation);if(!queued.compareAndSet(null,pending))return;
        try{pending.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).runDelayed(plugin,task->{if(queued.compareAndSet(pending,null)&&generation==lifecycle)try{checkSupport(entity,generation);}catch(RuntimeException error){reportSupport(error,generation);}},()->queued.compareAndSet(pending,null),Math.max(1,delay));if(pending.task==null||generation!=lifecycle||queued.get()!=pending){queued.compareAndSet(pending,null);pending.cancel();}}
        catch(RuntimeException error){queued.compareAndSet(pending,null);reportSupport(error,generation);}
    }
    private boolean supportLive(org.bukkit.entity.Entity entity,long generation,RecipeBookSupports.Watch watch){return generation==lifecycle&&loaded&&plugin.isEnabled()&&supportWatch==watch&&watch.live()&&Bukkit.isOwnedByCurrentRegion(entity)&&furniture.isValid();}
    private void checkSupport(org.bukkit.entity.Entity entity,long generation){
        var watch=supportWatch;if(watch==null||!supportLive(entity,generation,watch)||reading.get()!=null)return;
        if(net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()||((BukkitFurniture)furniture).isMoving()){requestSupport(entity,generation,20);return;}
        var origin=location();var address=BookSupportPhysics.address(origin.getX(),origin.getY(),origin.getZ(),origin.getYaw());var support=address.support(origin.getWorld());
        if(address.y()<origin.getWorld().getMinHeight()||address.y()>=origin.getWorld().getMaxHeight()){removeUnsupported();return;}
        if(!support.getWorld().isChunkLoaded(address.supportX()>>4,address.supportZ()>>4))return;
        var sample=new Read(generation,watch,watch.revision(),origin,address);if(!reading.compareAndSet(null,sample))return;
        if(Bukkit.isOwnedByCurrentRegion(support)){
            try{finishSupport(entity,sample,sturdy(support,address.face()));}catch(RuntimeException error){reportSupport(error,generation);}finally{reading.compareAndSet(sample,null);}return;
        }
        try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,support,task->{
            if(generation!=lifecycle||!plugin.isEnabled()||!watch.live()){reading.compareAndSet(sample,null);return;}
            Boolean survives=null;try{if(support.getWorld().isChunkLoaded(address.supportX()>>4,address.supportZ()>>4)&&Bukkit.isOwnedByCurrentRegion(support))survives=sturdy(support,address.face());}catch(RuntimeException error){reportSupport(error,generation);}
            Boolean answer=survives;
            try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(plugin,ignored->{if(reading.get()!=sample)return;try{if(answer!=null)finishSupport(entity,sample,answer);}catch(RuntimeException error){reportSupport(error,generation);}finally{reading.compareAndSet(sample,null);}},()->reading.compareAndSet(sample,null));}
            catch(RuntimeException error){reading.compareAndSet(sample,null);reportSupport(error,generation);}
        });}catch(RuntimeException error){reading.compareAndSet(sample,null);reportSupport(error,generation);}
    }
    private void finishSupport(org.bukkit.entity.Entity entity,Read sample,boolean survives){
        if(!supportLive(entity,sample.generation(),sample.watch())||!sample.origin().equals(location()))return;
        if(sample.revision()!=sample.watch().revision()){reading.compareAndSet(sample,null);requestSupport(entity,sample.generation(),1);return;}
        supportFailureReported.set(false);if(!survives)removeUnsupported();
    }
    private void reportSupport(RuntimeException error,long generation){if(generation==lifecycle&&plugin.isEnabled()&&supportFailureReported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Book support check deferred until the next physics/chunk/reload notification",error);}
    private static boolean sturdy(Location support, BlockFace face) { return support.getBlock().getBlockData().isFaceSturdy(face, BlockSupport.FULL); }
    private void removeUnsupported() {
        if (furniture.isValid()) CraftEngineFurniture.remove(furniture,
                Boolean.TRUE.equals(location().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS)), true);
    }
}
