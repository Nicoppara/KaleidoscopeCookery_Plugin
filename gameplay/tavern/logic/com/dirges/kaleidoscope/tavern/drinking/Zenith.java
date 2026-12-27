package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.potion.*;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Native Folia teleport completion preserves source momentum and applies the aftermath once. */
final class Zenith implements Listener,AutoCloseable {
    static final String EFFECT="kaleidoscope_tavern:zenith",SOUND="minecraft:item.chorus_fruit.teleport";
    private static final class Pending {
        final LivingEntity original;final UUID id;final AtomicBoolean reported=new AtomicBoolean();volatile LivingEntity delivered;
        Pending(LivingEntity actor){original=actor;id=actor.getUniqueId();}
    }
    private final AddonPlugin plugin;
    private final ConcurrentMap<UUID,Pending> pending=new ConcurrentHashMap<>();
    private volatile boolean closed;
    Zenith(AddonPlugin plugin){this.plugin=plugin;net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);}
    static Location destination(Location origin,int highestBlock){int surface=highestBlock+1;return origin.getBlockY()>=surface?null:new Location(origin.getWorld(),origin.getBlockX()+.5,surface,origin.getBlockZ()+.5,origin.getYaw(),origin.getPitch());}
    private boolean live(Pending request){return !closed&&plugin.isEnabled()&&pending.get(request.id)==request;}
    void apply(LivingEntity actor){
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead()||pending.containsKey(actor.getUniqueId()))return;
        var request=new Pending(actor);var origin=actor.getLocation();
        if(!origin.getWorld().isChunkLoaded(origin.getBlockX()>>4,origin.getBlockZ()>>4)||!Bukkit.isOwnedByCurrentRegion(origin))return;
        var destination=destination(origin,origin.getWorld().getHighestBlockYAt(origin.getBlockX(),origin.getBlockZ(),HeightMap.MOTION_BLOCKING));if(destination==null||pending.putIfAbsent(request.id,request)!=null)return;
        if(!live(request)){pending.remove(request.id,request);return;}
        try{
            origin.getWorld().playSound(origin,SOUND,SoundCategory.PLAYERS,1,1);
            if(destination==null||destination.getWorld()==null||!live(request)||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead()){pending.remove(request.id,request);return;}
            var current=actor.getLocation();if(current.getWorld()!=origin.getWorld()||current.getX()!=origin.getX()||current.getY()!=origin.getY()||current.getZ()!=origin.getZ()){pending.remove(request.id,request);return;}
            destination.checkFinite();
            plugin.context().entities().teleportThenPreservingVelocity(actor,destination,()->complete(request,actor)).whenComplete((accepted,failure)->{
                if(failure!=null){pending.remove(request.id,request);report(request,failure);}else if(!Boolean.TRUE.equals(accepted))pending.remove(request.id,request);
            });
        }catch(RuntimeException error){pending.remove(request.id,request);report(request,error);}
    }
    private void complete(Pending request,LivingEntity actor){
        if(!live(request)){pending.remove(request.id,request);return;}
        try{
            if(!actor.getUniqueId().equals(request.id)){pending.remove(request.id,request);return;}request.delivered=actor;
            Runnable finish=()->{
                try{
                    if(!live(request)||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead())return;
                    actor.setFallDistance(0);actor.getWorld().playSound(actor.getLocation(),SOUND,SoundCategory.PLAYERS,1,1);
                    if(live(request)&&Bukkit.isOwnedByCurrentRegion(actor)&&actor.isValid()&&!actor.isDead())actor.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER,600,0));
                }catch(RuntimeException|LinkageError error){report(request,error);}finally{pending.remove(request.id,request);}
            };
            if(Bukkit.isOwnedByCurrentRegion(actor))finish.run();
            else if(net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin,task->finish.run(),()->pending.remove(request.id,request))==null)pending.remove(request.id,request);
        }catch(RuntimeException|LinkageError error){pending.remove(request.id,request);report(request,error);}
    }
    private void forget(LivingEntity actor){pending.computeIfPresent(actor.getUniqueId(),(id,request)->request.original==actor||request.delivered==actor?null:request);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void death(EntityDeathEvent event){forget(event.getEntity());}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent event){forget(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR) public void unload(EntitiesUnloadEvent event){if(!pending.isEmpty())for(var entity:event.getEntities())if(entity instanceof LivingEntity actor)forget(actor);}
    private void report(Pending request,Throwable error){if(!closed&&request.reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Zenith teleport failed",error);}
    @Override public void close(){closed=true;pending.clear();HandlerList.unregisterAll(this);}
}
