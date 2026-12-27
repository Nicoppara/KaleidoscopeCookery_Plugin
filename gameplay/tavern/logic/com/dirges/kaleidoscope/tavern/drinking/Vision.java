package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.*;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class Vision implements AutoCloseable {
    static final String EFFECT="kaleidoscope_tavern:vision";
    static final String SOUND="kaleidoscope_tavern:effect.vision";
    private static final class Native {
        static final Class<?> LIVING;
        static final Method SOURCE;
        static{try{LIVING=Class.forName("net.minecraft.world.entity.LivingEntity");SOURCE=Class.forName("net.minecraft.world.entity.Entity").getMethod("getSoundSource");}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    private static final class Scope {
        final LivingEntity actor;final World world;final UUID id;final int level;final AtomicBoolean reported=new AtomicBoolean();volatile long pulse;
        Scope(LivingEntity actor,int level){this.actor=actor;this.level=level;world=actor.getWorld();id=actor.getUniqueId();}
    }
    private final AddonPlugin plugin;
    private final TavernEffects effects;
    private final ConcurrentMap<UUID,Scope> scopes=new ConcurrentHashMap<>();
    private volatile boolean closed;
    Vision(AddonPlugin plugin,TavernEffects effects){this.plugin=plugin;this.effects=effects;if(!Native.SOURCE.getReturnType().isEnum())throw new IllegalStateException("Native entity sound category changed");}
    static boolean due(int remaining){return remaining>0&&remaining%50==0;}
    static int radius(int level){if(level<0||level>255)throw new IllegalArgumentException("Invalid vision amplifier");return Math.min(level+1,3)*6;}
    void changed(LivingEntity actor){
        if(closed||!Bukkit.isOwnedByCurrentRegion(actor))return;int level=effects.effectLevel(actor,EFFECT);if(level<0){departed(actor);return;}
        UUID id=actor.getUniqueId();var old=scopes.get(id);if(old!=null&&old.actor==actor&&old.world==actor.getWorld()&&old.level==level)return;
        var next=new Scope(actor,level);scopes.put(id,next);if(closed)scopes.remove(id,next);
    }
    void departed(LivingEntity actor){scopes.computeIfPresent(actor.getUniqueId(),(id,scope)->scope.actor==actor?null:scope);}
    private boolean live(Scope scope,long pulse){return !closed&&plugin.isEnabled()&&scopes.get(scope.id)==scope&&scope.pulse==pulse&&effects.has(scope.id,EFFECT);}
    void tick(LivingEntity actor,int remaining){
        if(closed||!due(remaining)||!Bukkit.isOwnedByCurrentRegion(actor))return;changed(actor);var scope=scopes.get(actor.getUniqueId());if(scope==null)return;
        long pulse=++scope.pulse;var fresh=new AtomicBoolean();
        try{EffectEntities.visit(plugin,actor,actor.getBoundingBox().expand(radius(scope.level)),Native.LIVING,LivingEntity.class,()->live(scope,pulse),target->{
            if(target.getUniqueId().equals(scope.id)||target.isDead())return;
            if(!target.hasPotionEffect(PotionEffectType.GLOWING))fresh.set(true);
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,60,0));
        }).whenComplete((ignored,error)->{if(error!=null)report(scope,error);if(fresh.get())cue(scope,pulse);});}catch(RuntimeException error){report(scope,error);}
    }
    private void cue(Scope scope,long pulse){
        Runnable sound=()->{if(!live(scope,pulse)||scope.actor.getWorld()!=scope.world||scope.actor.isSilent())return;try{
            var category=SoundCategory.valueOf(((Enum<?>)Native.SOURCE.invoke(CraftEntityProxy.INSTANCE.getEntity(scope.actor))).name());
            scope.world.playSound(scope.actor.getLocation(),SOUND,category,1,1);
        }catch(ReflectiveOperationException|RuntimeException error){report(scope,error);}};
        try{if(Bukkit.isOwnedByCurrentRegion(scope.actor))sound.run();else net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(scope.actor).run(plugin,task->sound.run(),null);}catch(RuntimeException error){report(scope,error);}
    }
    private void report(Scope scope,Throwable error){if(scope.reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Vision effect pulse failed",error);}
    @Override public void close(){closed=true;scopes.clear();}
}
