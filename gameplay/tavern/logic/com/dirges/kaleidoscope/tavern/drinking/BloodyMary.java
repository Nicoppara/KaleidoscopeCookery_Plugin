package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDeathEvent;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/** A kill earns its healing while the effect is present, including its last visible tick. */
final class BloodyMary implements Listener,AutoCloseable {
    static final String EFFECT="kaleidoscope_tavern:bloody_mary";
    private static final class Native {
        static final Method MAX_HEALTH,HEAL;
        static{try{Class<?> living=Class.forName("net.minecraft.world.entity.LivingEntity");MAX_HEALTH=living.getMethod("getMaxHealth");HEAL=living.getMethod("heal",float.class);}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    private final AddonPlugin plugin;
    private final TavernEffects effects;
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile boolean closed;
    BloodyMary(AddonPlugin plugin,TavernEffects effects){this.plugin=plugin;this.effects=effects;if(Native.MAX_HEALTH.getReturnType()!=float.class||Native.HEAL.getReturnType()!=void.class)throw new IllegalStateException("Native healing signatures changed");net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);}
    static int amount(float maximum){return (int)Math.floor(maximum/3.0f);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void death(EntityDeathEvent event){
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(event.getEntity())||!(event.getDamageSource().getCausingEntity() instanceof LivingEntity killer)||killer==event.getEntity()||!effects.has(killer.getUniqueId(),EFFECT))return;
        try{
            int amount=amount((float)Native.MAX_HEALTH.invoke(CraftEntityProxy.INSTANCE.getEntity(event.getEntity())));if(amount<=0)return;
            if(Bukkit.isOwnedByCurrentRegion(killer))heal(killer,amount);
            else net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(killer).run(plugin,task->{if(!event.isCancelled())heal(killer,amount);},null);
        }catch(ReflectiveOperationException|RuntimeException error){report(error);}
    }
    private void heal(LivingEntity killer,int amount){
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(killer)||!killer.isValid()||killer.isDead())return;
        try{Native.HEAL.invoke(CraftEntityProxy.INSTANCE.getEntity(killer),(float)amount);}catch(ReflectiveOperationException|RuntimeException error){report(error);}
    }
    private void report(Throwable error){if(!closed&&reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Bloody Mary healing failed",error);}
    @Override public void close(){closed=true;HandlerList.unregisterAll(this);}
}
