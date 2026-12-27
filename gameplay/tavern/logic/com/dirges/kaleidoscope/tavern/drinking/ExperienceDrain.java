package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Local pulses use the native typed spatial query; remote chunks run on their own Folia owner. */
final class ExperienceDrain implements AutoCloseable {
    static final String EFFECT="kaleidoscope_tavern:xp_drain";
    private static final class Native {
        static final Class<?> ORB;
        static final Method TOUCH;
        static final Field TICK, XP_DELAY;
        static {
            try {
                Class<?> player=Class.forName("net.minecraft.world.entity.player.Player");
                TICK=Class.forName("net.minecraft.world.entity.Entity").getField("tickCount");
                XP_DELAY=player.getField("takeXpDelay");
                ORB=Class.forName("net.minecraft.world.entity.ExperienceOrb");
                TOUCH=ORB.getMethod("playerTouch",player);
                Class.forName("net.minecraft.world.level.EntityGetter").getMethod("getEntitiesOfClass",Class.class,Class.forName("net.minecraft.world.phys.AABB"),java.util.function.Predicate.class);
            }catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}
        }
    }
    private static final class Scope {
        final Player actor;final World world;final UUID id;final AtomicBoolean reported=new AtomicBoolean();volatile long pulse;
        Scope(Player actor){this.actor=actor;world=actor.getWorld();id=actor.getUniqueId();}
    }
    private final AddonPlugin plugin;
    private final TavernEffects effects;
    private final ConcurrentMap<UUID,Scope> scopes=new ConcurrentHashMap<>();
    private volatile boolean closed;
    ExperienceDrain(AddonPlugin plugin,TavernEffects effects){this.plugin=plugin;this.effects=effects;if(Native.TOUCH.getReturnType()!=void.class||Native.TICK.getType()!=int.class||Native.XP_DELAY.getType()!=int.class)throw new IllegalStateException("Native XP pickup/timing signatures changed");}
    void changed(LivingEntity actor){
        if(closed||!(actor instanceof Player player)||!Bukkit.isOwnedByCurrentRegion(actor))return;
        if(!effects.has(player.getUniqueId(),EFFECT)){departed(actor);return;}
        UUID id=player.getUniqueId();var old=scopes.get(id);if(old!=null&&old.actor==player&&old.world==player.getWorld())return;
        var next=new Scope(player);scopes.put(id,next);if(closed)scopes.remove(id,next);
    }
    void departed(LivingEntity actor){scopes.computeIfPresent(actor.getUniqueId(),(id,scope)->scope.actor==actor?null:scope);}
    private boolean live(Scope scope,long pulse){return !closed&&plugin.isEnabled()&&scopes.get(scope.id)==scope&&scope.pulse==pulse&&effects.has(scope.id,EFFECT);}
    void tick(LivingEntity actor){
        if(closed||!(actor instanceof Player player)||!Bukkit.isOwnedByCurrentRegion(actor)||!effects.has(actor.getUniqueId(),EFFECT))return;
        changed(player);var scope=scopes.get(player.getUniqueId());if(scope==null)return;
        try{
            Object nativePlayer=CraftEntityProxy.INSTANCE.getEntity(player);
            // Source writes the native delay before testing the pulse. Bukkit's setter adds a
            // PLUGIN cooldown event, which is not part of either this reset or the natural pickup.
            Native.XP_DELAY.setInt(nativePlayer,0);
            // CraftEntity's totalEntityAge is persisted, unlike the source's per-player tickCount.
            if(Native.TICK.getInt(nativePlayer)%ExperienceSiphon.INTERVAL!=0)return;
            long pulse=++scope.pulse;var point=player.getLocation();var area=player.getBoundingBox().expand(ExperienceSiphon.RADIUS);
            EffectEntities.visit(plugin,player,area,Native.ORB,ExperienceOrb.class,()->live(scope,pulse),orb->process(scope,pulse,point,orb)).whenComplete((ignored,error)->{if(error!=null)report(scope,error);});
        }catch(ReflectiveOperationException|RuntimeException error){report(scope,error);}
    }
    private void process(Scope scope,long pulse,Location snapshot,ExperienceOrb orb){
        if(!live(scope,pulse)||!Bukkit.isOwnedByCurrentRegion(orb)||!orb.isValid()||orb.isDead()||orb.getWorld()!=scope.world)return;
        try{
            boolean shared=Bukkit.isOwnedByCurrentRegion(scope.actor);Location feet=snapshot;if(shared){if(scope.actor.getWorld()!=scope.world)return;feet=scope.actor.getLocation();}
            var position=orb.getLocation();var pull=ExperienceSiphon.pull(feet.getX(),feet.getY(),feet.getZ(),position.getX(),position.getY(),position.getZ());if(!live(scope,pulse))return;
            if(pull.touch()&&shared){
                Object nativePlayer=CraftEntityProxy.INSTANCE.getEntity(scope.actor);
                Native.TOUCH.invoke(CraftEntityProxy.INSTANCE.getEntity(orb),nativePlayer);
                if(Bukkit.isOwnedByCurrentRegion(scope.actor))Native.XP_DELAY.setInt(nativePlayer,0);
            }
            else orb.setVelocity(new Vector(pull.x(),pull.y(),pull.z()));
        }catch(ReflectiveOperationException|RuntimeException error){report(scope,error);}
    }
    private void report(Scope scope,Throwable error){if(scope.reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"XP attraction pulse failed; preserving native orbs",error);}
    @Override public void close(){closed=true;scopes.clear();}
}
