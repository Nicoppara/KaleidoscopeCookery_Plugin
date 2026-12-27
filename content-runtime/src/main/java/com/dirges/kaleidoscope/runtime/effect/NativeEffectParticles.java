package com.dirges.kaleidoscope.runtime.effect;

import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Supplier;
import java.util.function.Consumer;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Shared native hook; status changes write metadata once, without particle tasks or viewer scans. */
public final class NativeEffectParticles implements AutoCloseable {
    static final String TARGET="net.minecraft.world.entity.LivingEntity",BRIDGE=EffectParticleBridge.class.getName();
    private record Actor(LivingEntity entity,Object nativeEntity,UUID id){ }
    private final UUID owner=UUID.randomUUID();
    private final Plugin plugin;
    private final Method update,remove,discard,disable,unregister,create,schedule;
    private final Field schedulerField;
    private final Object particleType;
    private final ConcurrentMap<UUID,Actor> actors=new ConcurrentHashMap<>();
    private final Map<Integer,Object> colors=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile boolean closed;
    public NativeEffectParticles(Plugin plugin){
        this.plugin=plugin;
        try{
            Class<?> entity=Class.forName("net.minecraft.world.entity.Entity"),living=Class.forName(TARGET),accessor=Class.forName("net.minecraft.network.syncher.EntityDataAccessor"),metadata=Class.forName("net.minecraft.network.syncher.SynchedEntityData");
            if(living.getDeclaredMethod("updateSynchronizedMobEffectParticles").getReturnType()!=void.class||living.getDeclaredMethod("removeEffectParticles").getReturnType()!=void.class)throw new IllegalStateException("Native particle update signatures changed");
            var particleField=living.getDeclaredField("DATA_EFFECT_PARTICLES");particleField.setAccessible(true);var ambientField=living.getDeclaredField("DATA_EFFECT_AMBIENCE_ID");ambientField.setAccessible(true);
            var loader=living.getClassLoader();Class<?> bridge;
            try{bridge=Class.forName(BRIDGE,false,loader);}catch(ClassNotFoundException absent){
                var locator=com.dirges.kaleidoscope.runtime.util.BridgeBytecode.locator(getClass().getClassLoader());var projection=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(EffectParticleProjection.class.getName()).resolve(),locator).make();
                bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(BRIDGE).resolve(),locator).make().include(projection).load(loader,com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();
            }
            bridge.getMethod("configure",Method.class,Method.class,Method.class,Object.class,Object.class).invoke(null,entity.getMethod("getEntityData"),metadata.getMethod("get",accessor),metadata.getMethod("set",accessor,Object.class),particleField.get(null),ambientField.get(null));
            update=bridge.getMethod("update",UUID.class,Object.class,UUID.class,List.class);remove=bridge.getMethod("remove",UUID.class,Object.class,UUID.class);discard=bridge.getMethod("discard",UUID.class,Object.class,UUID.class);disable=bridge.getMethod("disable",UUID.class);unregister=bridge.getMethod("unregister",UUID.class);
            particleType=Class.forName("net.minecraft.core.particles.ParticleTypes").getField("ENTITY_EFFECT").get(null);create=Class.forName("net.minecraft.core.particles.ColorParticleOption").getMethod("create",Class.forName("net.minecraft.core.particles.ParticleType"),int.class);
            schedulerField=Class.forName("org.bukkit.craftbukkit.entity.CraftEntity").getField("taskScheduler");schedule=schedulerField.getType().getMethod("schedule",Consumer.class,Consumer.class,long.class);
            bridge.getMethod("register",UUID.class,Supplier.class).invoke(null,owner,(Supplier<AutoCloseable>)Control::new);
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind native status particles",error);}
    }
    public void update(LivingEntity entity,List<Integer> rgb){
        if(closed||!Bukkit.isOwnedByCurrentRegion(entity))return;if(rgb.isEmpty()){remove(entity);return;}
        try{
            var values=new ArrayList<Object>(rgb.size());for(int color:rgb){if(color<0||color>0xFFFFFF)throw new IllegalArgumentException("Invalid status RGB");Object value=colors.get(color);if(value==null){value=create.invoke(null,particleType,0xFF000000|color);colors.put(color,value);}values.add(value);}
            var actor=new Actor(entity,CraftEntityProxy.INSTANCE.getEntity(entity),entity.getUniqueId());synchronized(actors){if(closed)return;actors.put(actor.id,actor);}update.invoke(null,owner,actor.nativeEntity,actor.id,values);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError error){report(error);}
    }
    public void remove(LivingEntity entity){var actor=actors.get(entity.getUniqueId());if(actor!=null&&actor.entity==entity&&actors.remove(actor.id,actor))retire(actor);}
    private void retire(Actor actor){
        try{if(Bukkit.isOwnedByCurrentRegion(actor.entity)&&actor.entity.isValid()&&CraftEntityProxy.INSTANCE.getEntity(actor.entity)==actor.nativeEntity)remove.invoke(null,owner,actor.nativeEntity,actor.id);else discard.invoke(null,owner,actor.nativeEntity,actor.id);}
        catch(ReflectiveOperationException|RuntimeException|LinkageError error){report(error);}
    }
    private void report(Throwable error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Custom effect particle projection failed",error);}
    @Override public void close(){
        List<Actor> retiring;synchronized(actors){if(closed)return;closed=true;retiring=List.copyOf(actors.values());}try{disable.invoke(null,owner);}catch(ReflectiveOperationException|RuntimeException|LinkageError error){report(error);}
        Plugin scheduler=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");var pending=new ArrayList<CompletableFuture<Void>>();
        for(var actor:retiring){
            var done=new CompletableFuture<Void>();pending.add(done);Runnable cleanup=()->{try{retire(actor);}finally{actors.remove(actor.id,actor);done.complete(null);}};
            Runnable retired=()->{try{discard.invoke(null,owner,actor.nativeEntity,actor.id);}catch(ReflectiveOperationException error){report(error);}finally{actors.remove(actor.id,actor);done.complete(null);}};
            try{
                if(Bukkit.isOwnedByCurrentRegion(actor.entity))cleanup.run();
                else if(scheduler!=null&&scheduler.isEnabled()){if(net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor.entity).run(scheduler,task->cleanup.run(),retired)==null)retired.run();}
                else if(!(boolean)schedule.invoke(schedulerField.get(actor.entity),(Consumer<Object>)ignored->cleanup.run(),(Consumer<Object>)ignored->retired.run(),1L))retired.run();
            }catch(ReflectiveOperationException|RuntimeException error){retired.run();report(error);}
        }
        CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new)).whenComplete((ignored,error)->{colors.clear();try{unregister.invoke(null,owner);}catch(ReflectiveOperationException failure){report(failure);}});
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){return builder.visit(Advice.to(Updated.class).on(named("updateSynchronizedMobEffectParticles").or(named("removeEffectParticles")).and(takesArguments(0))));}
    public static final class Updated {
        @Advice.OnMethodExit public static void exit(@Advice.This Object actor,@Advice.FieldValue("uuid") UUID id,@Advice.Origin("#m") String method){EffectParticleBridge.refresh(actor,id,method.equals("updateSynchronizedMobEffectParticles"));}
    }
    private static final class Control implements AutoCloseable {
        final Instrumentation instrumentation;final ResettableClassFileTransformer transformer;
        Control(){
            Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
            var failure=new AtomicReference<Throwable>();var changed=new AtomicInteger();
            transformer=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION).with(new AgentBuilder.Listener.Adapter(){
                @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){if(name.equals(TARGET))failure.compareAndSet(null,error);}
                @Override public void onTransformation(TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){if(type.getName().equals(TARGET))changed.incrementAndGet();}
            }).type(named(TARGET)).transform((builder,type,loader,module,domain)->visitor(builder)).installOn(instrumentation);
            if(failure.get()!=null||changed.get()!=1){transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);throw new IllegalStateException("Native status particle hook incomplete",failure.get());}
        }
        @Override public void close(){if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Cannot restore native status particle methods");}
    }
}
