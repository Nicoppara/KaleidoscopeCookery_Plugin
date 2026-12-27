package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Source material colors and rhombus art, shown without changing device or item data. */
public final class ShakerOverlay implements Listener,AutoCloseable {
    // shortcut: vanilla action-bar anchor and five-tick sampling; exact source screen coordinates need client GUI support.
    private static final net.kyori.adventure.key.Key FONT=net.kyori.adventure.key.Key.key("kaleidoscope_tavern:shaker_ingredients");
    private static final class View {
        final Player player;ScheduledTask task;Component last=Component.empty();int ticks;
        View(Player player){this.player=player;}
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final Map<UUID,View> views=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private final Method pickable,spectator,rootVehicle;
    private volatile boolean closed;
    private volatile boolean tracking;
    private ScheduledTask monitor;
    public ShakerOverlay(KaleidoscopeTavernPlugin plugin){
        this.plugin=plugin;
        try{Class<?> entity=Class.forName("net.minecraft.world.entity.Entity");pickable=entity.getMethod("isPickable");spectator=entity.getMethod("isSpectator");rootVehicle=entity.getMethod("getRootVehicle");}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind shaker overlay targeting",error);}
    }
    public void start(){
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        monitor=net.kaleidoscope.lib.api.runtime.ModuleTasks.global().runAtFixedRate(plugin,task->{
            boolean needed=ShakerController.anyLoaded();
            if(closed||needed==tracking)return;
            tracking=needed;
            if(needed){for(Player player:Bukkit.getOnlinePlayers())watch(player);}
            else for(View view:List.copyOf(views.values()))retire(view);
        },1,10);
    }
    @EventHandler public void join(PlayerJoinEvent event){if(tracking)watch(event.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent event){View view=views.get(event.getPlayer().getUniqueId());if(view!=null&&view.player==event.getPlayer())retire(view);}
    private void watch(Player player){
        View view=new View(player),old;
        synchronized(views){if(closed||!tracking)return;var current=views.get(player.getUniqueId());if(current!=null&&current.player==player)return;old=views.put(player.getUniqueId(),view);}
        if(old!=null)retire(old);
        view.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).runAtFixedRate(plugin,task->tick(view),()->retire(view),1,5);
        if(view.task==null||closed||views.get(player.getUniqueId())!=view)retire(view);
    }
    private void tick(View view){
        Player player=view.player;
        if(closed||!plugin.isEnabled()||views.get(player.getUniqueId())!=view||Bukkit.getPlayer(player.getUniqueId())!=player){retire(view);return;}
        if(!Bukkit.isOwnedByCurrentRegion(player))return;
        try{
            // The active shaker already owns this action-bar channel for its timing marker.
            if(player.hasActiveItem()&&ShakerData.shaker(player.getActiveItem())){view.last=Component.empty();return;}
            Component next=player.isDead()||player.getGameMode()==GameMode.SPECTATOR||!ShakerController.anyLoaded()||CraftEngine.instance().isReloading()?Component.empty():target(player);
            if(next==null)next=Component.empty();view.ticks+=5;
            if(!next.equals(Component.empty())&&(!next.equals(view.last)||view.ticks>=20)){player.sendActionBar(next);view.ticks=0;}
            view.last=next;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError error){retire(view);if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Shaker material overlay stopped for this viewer",error);}
    }
    private Component target(Player player)throws ReflectiveOperationException{
        double blocks=player.getAttribute(com.dirges.kaleidoscope.runtime.util.Attributes.get("block_interaction_range")).getValue(),entities=player.getAttribute(com.dirges.kaleidoscope.runtime.util.Attributes.get("entity_interaction_range")).getValue(),range=Math.max(blocks,entities);
        if(!Double.isFinite(range)||range<=0||range>64||blocks<=0)return null;
        var eye=player.getEyeLocation();var direction=eye.getDirection();double endX=eye.getX()+direction.getX()*range,endZ=eye.getZ()+direction.getZ()*range;var world=player.getWorld();
        int minX=(int)Math.floor(Math.min(eye.getX(),endX)-1)>>4,maxX=(int)Math.floor(Math.max(eye.getX(),endX)+1)>>4,minZ=(int)Math.floor(Math.min(eye.getZ(),endZ)-1)>>4,maxZ=(int)Math.floor(Math.max(eye.getZ(),endZ)+1)>>4;
        if(!ShakerController.present(world,minX,minZ,maxX,maxZ)||!com.dirges.kaleidoscope.runtime.util.ItemData.owned(world,minX,minZ,maxX,maxZ))return null;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)if(!world.isChunkLoaded(x,z))return null;
        if(entities<=0)return null;
        Object vehicle=rootVehicle.invoke(CraftEntityProxy.INSTANCE.getEntity(player));
        var hit=world.rayTraceEntities(eye,direction,entities,0,actor->actor!=player&&selectable(actor,vehicle));
        if(hit==null)return null;
        var shaker=DrinkFurniture.shakerAt(hit.getHitEntity());
        if(shaker==null)return null;
        var obstruction=world.rayTraceBlocks(eye,direction,Math.min(blocks,hit.getHitPosition().distance(eye.toVector())),FluidCollisionMode.NEVER,false);
        return obstruction==null?shaker.ingredientHint():null;
    }
    private boolean selectable(Entity actor,Object vehicle){
        if(!Bukkit.isOwnedByCurrentRegion(actor))return false;
        try{Object raw=CraftEntityProxy.INSTANCE.getEntity(actor);return rootVehicle.invoke(raw)!=vehicle&&(boolean)pickable.invoke(raw)&&!(boolean)spectator.invoke(raw);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    public static Component ingredients(List<ItemStack> items,CocktailIngredients definitions){
        Component result=Component.empty();
        for(var item:items){if(!result.equals(Component.empty()))result=result.append(Component.text("\ue001").font(FONT));
            var definition=definitions.get(Items.id(item));result=result.append(material(com.dirges.kaleidoscope.runtime.util.ItemData.name(item),definition==null?-1:definition.color()));}
        return result;
    }
    // Source defaults all have color tags; uncolored operator additions fall back to their names.
    static Component material(Component name,int color){return color<0?name.color(NamedTextColor.GRAY):com.dirges.kaleidoscope.runtime.util.TextPresentation.noShadow(Component.text("\ue000").font(FONT).color(TextColor.color(color)));}
    private void retire(View view){
        views.remove(view.player.getUniqueId(),view);var task=view.task;if(task!=null)task.cancel();
    }
    @Override public void close(){List<View> old;synchronized(views){closed=true;old=List.copyOf(views.values());views.clear();}if(monitor!=null)monitor.cancel();HandlerList.unregisterAll(this);for(var view:old)retire(view);}
}
