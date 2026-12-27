package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** One source snapshot per instant cast; entity actions and protection execute on the target owner. */
final class InstantWaves implements Listener,AutoCloseable {
    private static final net.kyori.adventure.text.Component GRUMM=net.kyori.adventure.text.Component.text("Grumm");
    private static final class Native {
        static final Class<?> MOB,LIVING;
        static final Method EYE,LOOK,HEALTH,HEIGHT,WIDTH,SOURCES,SONIC;
        static final Field CANCELLED;
        static{try{
            Class<?> entity=Class.forName("net.minecraft.world.entity.Entity"),level=Class.forName("net.minecraft.world.level.Level"),server=Class.forName("net.minecraft.server.level.ServerLevel"),sources=Class.forName("net.minecraft.world.damagesource.DamageSources"),damage=Class.forName("net.minecraft.world.damagesource.DamageSource");
            MOB=Class.forName("net.minecraft.world.entity.Mob");LIVING=Class.forName("net.minecraft.world.entity.LivingEntity");EYE=entity.getMethod("getEyePosition");LOOK=entity.getMethod("getLookAngle");HEALTH=LIVING.getMethod("getHealth");HEIGHT=entity.getMethod("getBbHeight");WIDTH=entity.getMethod("getBbWidth");SOURCES=level.getMethod("damageSources");SONIC=sources.getMethod("sonicBoom",entity);
            CANCELLED=entity.getField("lastDamageCancelled");
        }catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    private static final class Cast {
        final LivingEntity actor;final UUID id;final World world;final Location origin;final BoundingBox area;final ProtectionAccess protection;
        final AtomicReference<CompletableFuture<Player>> subject=new AtomicReference<>();final AtomicBoolean reported=new AtomicBoolean();
        Cast(LivingEntity actor,double radius){this.actor=actor;id=actor.getUniqueId();world=actor.getWorld();origin=actor.getLocation();area=actor.getBoundingBox().expand(radius);protection=com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance();}
    }
    private final AddonPlugin plugin;
    private final Set<Cast> casts=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    InstantWaves(AddonPlugin plugin){this.plugin=plugin;if(Native.HEALTH.getReturnType()!=float.class||Native.CANCELLED.getType()!=boolean.class)throw new IllegalStateException("Native instant wave signatures changed");net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);}
    private boolean active(Cast cast){return !closed&&plugin.isEnabled()&&casts.contains(cast);}
    private boolean target(Cast cast,LivingEntity target){return active(cast)&&Bukkit.isOwnedByCurrentRegion(target)&&target.isValid()&&!target.isDead()&&target.getWorld()==cast.world&&cast.area.overlaps(target.getBoundingBox());}
    private Cast begin(LivingEntity actor,double radius){if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead())return null;var cast=new Cast(actor,radius);casts.add(cast);if(closed){casts.remove(cast);return null;}return cast;}
    void upsideDown(LivingEntity actor){
        Cast cast=begin(actor,16);if(cast==null)return;
        try{EffectEntities.visitAsync(plugin,actor,cast.area,Native.MOB,Mob.class,()->active(cast),mob->permit(cast,mob,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT_ENTITY,target->{target.customName(GRUMM);target.setCustomNameVisible(false);})).whenComplete((ignored,error)->{if(error!=null)report(cast,error);casts.remove(cast);});}
        catch(RuntimeException|LinkageError error){casts.remove(cast);report(cast,error);}
    }
    void shriek(LivingEntity actor){
        Cast cast=begin(actor,32);if(cast==null)return;
        try{
            Object nativeActor=CraftEntityProxy.INSTANCE.getEntity(actor),eye=Native.EYE.invoke(nativeActor),look=Native.LOOK.invoke(nativeActor),level=EntityProxy.INSTANCE.getLevel(nativeActor),sources=Native.SOURCES.invoke(level);
            var ray=new SonicDamageRay(Vec3Proxy.INSTANCE.getX(eye),Vec3Proxy.INSTANCE.getY(eye),Vec3Proxy.INSTANCE.getZ(eye),Vec3Proxy.INSTANCE.getX(look),Vec3Proxy.INSTANCE.getY(look),Vec3Proxy.INSTANCE.getZ(look),SonicDamageRay.damage((float)Native.HEALTH.invoke(nativeActor)));
            cast.world.playSound(cast.origin,"minecraft:entity.warden.sonic_boom",SoundCategory.PLAYERS,1,1);
            EffectEntities.visitAsync(plugin,actor,cast.area,Native.LIVING,LivingEntity.class,()->active(cast),target->{
                if(target.getUniqueId().equals(cast.id))return CompletableFuture.completedFuture(null);
                return permit(cast,target,net.kaleidoscope.lib.api.protection.ProtectionService.Action.DAMAGE_ENTITY,victim->{
                    if(actor instanceof Player&&victim instanceof Player&&!cast.world.getPVP())return;
                    try{
                        var point=victim.getLocation();Object nativeTarget=CraftEntityProxy.INSTANCE.getEntity(victim);
                        if(!ray.hits(point.getX(),point.getY(),point.getZ(),(float)Native.HEIGHT.invoke(nativeTarget),(float)Native.WIDTH.invoke(nativeTarget)))return;
                        Native.CANCELLED.setBoolean(nativeTarget,false);boolean accepted=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().sonicDamage(victim,actor,ray.damage());
                        // A rejected hit still pushes in the source; distinguish event cancellation from immunity/iframes.
                        if(active(cast)&&Bukkit.isOwnedByCurrentRegion(victim)&&victim.isValid()&&victim.getWorld()==cast.world&&(accepted||!Native.CANCELLED.getBoolean(nativeTarget)))victim.setVelocity(victim.getVelocity().add(ray.impulse()));
                    }catch(ReflectiveOperationException error){throw new IllegalStateException("Native sonic wave failed",error);}
                });
            }).handle((ignored,error)->{if(error!=null)report(cast,error);return (Void)null;}).thenCompose(ignored->onActor(cast,()->{
                var position=new Vector(ray.x(),ray.y(),ray.z());var step=new Vector(ray.dx()*2,ray.dy()*2,ray.dz()*2);
                for(int index=0;index<16;index++){position.add(step);cast.world.spawnParticle(Particle.SONIC_BOOM,position.getX(),position.getY(),position.getZ(),1,0,0,0,0);}
            })).whenComplete((ignored,error)->{if(error!=null)report(cast,error);casts.remove(cast);});
        }catch(ReflectiveOperationException|RuntimeException|LinkageError error){casts.remove(cast);report(cast,error);}
    }
    private CompletableFuture<Void> permit(Cast cast,LivingEntity entity,net.kaleidoscope.lib.api.protection.ProtectionService.Action flag,Consumer<LivingEntity> action){
        if(!target(cast,entity))return CompletableFuture.completedFuture(null);
        if(!(cast.actor instanceof Player player)){action.accept(entity);return CompletableFuture.completedFuture(null);}
        if(Bukkit.isOwnedByCurrentRegion(player)){
            if(player.isValid()&&!player.isDead()&&player.getWorld()==cast.world&&cast.protection.test(player,flag,entity)&&target(cast,entity))action.accept(entity);
            return CompletableFuture.completedFuture(null);
        }
        return subject(cast,player).thenCompose(subject->subject==null?CompletableFuture.completedFuture(null):onTarget(cast,entity,()->{if(cast.protection.test(subject,flag,entity)&&target(cast,entity))action.accept(entity);}));
    }
    private CompletableFuture<Player> subject(Cast cast,Player actor){
        var existing=cast.subject.get();if(existing!=null)return existing;var result=new CompletableFuture<Player>();if(!cast.subject.compareAndSet(null,result))return cast.subject.get();
        Runnable capture=()->{try{result.complete(active(cast)&&Bukkit.isOwnedByCurrentRegion(actor)&&actor.isValid()&&!actor.isDead()&&actor.getWorld()==cast.world?PlayerPermissionSnapshot.capture(actor,cast.origin,error->report(cast,error)):null);}catch(RuntimeException|LinkageError error){result.completeExceptionally(error);}};
        try{if(Bukkit.isOwnedByCurrentRegion(actor))capture.run();else if(net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin,task->capture.run(),()->result.complete(null))==null)result.complete(null);}catch(RuntimeException error){result.completeExceptionally(error);}return result;
    }
    private CompletableFuture<Void> onTarget(Cast cast,LivingEntity entity,Runnable action){
        return schedule(entity,()->{if(target(cast,entity))action.run();});
    }
    private CompletableFuture<Void> onActor(Cast cast,Runnable action){
        return schedule(cast.actor,()->{if(active(cast)&&cast.actor.isValid()&&!cast.actor.isDead()&&cast.actor.getWorld()==cast.world)action.run();});
    }
    private CompletableFuture<Void> schedule(LivingEntity entity,Runnable action){
        var result=new CompletableFuture<Void>();Runnable run=()->{try{action.run();result.complete(null);}catch(RuntimeException|LinkageError error){result.completeExceptionally(error);}};
        try{if(Bukkit.isOwnedByCurrentRegion(entity))run.run();else if(net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(plugin,task->run.run(),()->result.complete(null))==null)result.complete(null);}catch(RuntimeException error){result.completeExceptionally(error);}return result;
    }
    private void forget(LivingEntity actor){casts.removeIf(cast->cast.actor==actor);}
    void departed(LivingEntity actor){forget(actor);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void death(EntityDeathEvent event){forget(event.getEntity());}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent event){forget(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR) public void world(PlayerChangedWorldEvent event){forget(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR) public void unload(EntitiesUnloadEvent event){if(!casts.isEmpty())for(var entity:event.getEntities())if(entity instanceof LivingEntity actor)forget(actor);}
    private void report(Cast cast,Throwable error){if(!closed&&cast.reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Instant tavern wave failed",error);}
    @Override public void close(){closed=true;casts.clear();HandlerList.unregisterAll(this);}
}
