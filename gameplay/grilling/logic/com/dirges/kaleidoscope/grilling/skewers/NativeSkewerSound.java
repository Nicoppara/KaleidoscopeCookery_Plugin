package com.dirges.kaleidoscope.grilling.skewers;

import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.entity.Player;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BiFunction;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

public final class NativeSkewerSound implements AutoCloseable {
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private final ConcurrentMap<UUID,BiFunction<Object,Object,Object>> handlers;
    private final AtomicBoolean installed;
    private final Method level,play;
    private final Object empty,eat;
    private final java.util.function.Consumer<Throwable> errors;
    private final AtomicBoolean reported=new AtomicBoolean();
    @SuppressWarnings("unchecked") public NativeSkewerSound(java.util.function.Consumer<Throwable> errors){
        this.errors=errors;
        try {
            Class<?> entity=Class.forName("net.minecraft.world.entity.Entity"),world=Class.forName("net.minecraft.world.level.Level"),sound=Class.forName("net.minecraft.sounds.SoundEvent"),category=Class.forName("net.minecraft.sounds.SoundSource"),living=Class.forName("net.minecraft.world.entity.LivingEntity"),stack=Class.forName("net.minecraft.world.item.ItemStack");
            entity.getMethod("playSound",sound,float.class,float.class);
            Class.forName("net.minecraft.world.food.FoodProperties").getMethod("onConsume",world,living,stack,Class.forName("net.minecraft.world.item.component.Consumable"));Class.forName("net.minecraft.world.item.component.Consumable").getMethod("emitParticlesAndSounds",Class.forName("net.minecraft.util.RandomSource"),living,stack,int.class);
            level=entity.getMethod("level");play=world.getMethod("playSound",entity,double.class,double.class,double.class,sound,category,float.class,float.class);
            String name="com.dirges.kaleidoscope.grilling.skewers.SkewerEatingSoundBridge";Class<?> bridge;
            try{bridge=Class.forName(name,false,entity.getClassLoader());}catch(ClassNotFoundException missing){var locator=com.dirges.kaleidoscope.runtime.util.BridgeBytecode.locator(getClass().getClassLoader());bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(name).resolve(),locator).make().load(entity.getClassLoader(),com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
            handlers=(ConcurrentMap<UUID,BiFunction<Object,Object,Object>>)bridge.getField("handlers").get(null);installed=(AtomicBoolean)bridge.getField("installed").get(null);
            bridge.getField("uuid").set(null,entity.getMethod("getUUID"));
            Class<?> events=Class.forName("net.minecraft.sounds.SoundEvents");empty=events.getField("EMPTY").get(null);Object eating=events.getField("GENERIC_EAT").get(null);eat=sound.isInstance(eating)?eating:HolderProxy.INSTANCE.value(eating);
            bridge.getField("empty").set(null,empty);bridge.getField("eat").set(null,eat);bridge.getField("burp").set(null,events.getField("PLAYER_BURP").get(null));
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Skewer sound signatures changed",error);}
        Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
        if(!installed.compareAndSet(false,true))throw new IllegalStateException("Skewer sound hooks already active");handlers.clear();var failure=new AtomicReference<Throwable>();var changed=ConcurrentHashMap.<String>newKeySet();
        String[] targets={"net.minecraft.world.entity.Entity","net.minecraft.world.level.Level","net.minecraft.world.food.FoodProperties","net.minecraft.world.item.component.Consumable"};
        try{transformer=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION).with(new AgentBuilder.Listener.Adapter(){
            @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){failure.compareAndSet(null,error);}
            @Override public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){changed.add(type.getName());}
        }).type(namedOneOf(targets)).transform((builder,type,loader,module,domain)->{
            if(type.getName().endsWith("Entity"))return builder.visit(Advice.to(EntitySound.class).on(named("playSound").and(takesArguments(3))));
            if(type.getName().endsWith("Level"))return builder.visit(Advice.to(LevelSound.class).on(named("playSound").and(takesArguments(8)).and(takesArgument(4,named("net.minecraft.sounds.SoundEvent")))));
            if(type.getName().endsWith("Consumable"))return builder.visit(Advice.to(EmitScope.class).on(named("emitParticlesAndSounds").and(takesArguments(4))));
            return builder.visit(Advice.to(ConsumeScope.class).on(named("onConsume").and(takesArguments(4))));
        }).installOn(instrumentation);}catch(RuntimeException|Error error){installed.set(false);handlers.clear();throw error;}
        if(failure.get()!=null||changed.size()!=targets.length){transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);installed.set(false);handlers.clear();throw new IllegalStateException("Skewer sound hooks incomplete: "+changed,failure.get());}
    }
    public BiFunction<Object,Object,Object> start(Player actor){BiFunction<Object,Object,Object> handler=(sound,values)->{
        if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(actor))return false;
        try{float[] args=(float[])values;Object nativeActor=BukkitAdaptor.adapt(actor).minecraftPlayer();
            if(sound.equals(empty)&&actor.hasActiveItem()&&actor.getActiveItemUsedTime()<7)return true;
            play.invoke(level.invoke(nativeActor),nativeActor,actor.getX(),actor.getY(),actor.getZ(),sound.equals(empty)?eat:sound,SoundSourceProxy.PLAYERS,args[0],args[1]);return true;
        }catch(ReflectiveOperationException|RuntimeException error){if(reported.compareAndSet(false,true))errors.accept(error);return false;}
    };handlers.put(actor.getUniqueId(),handler);return handler;}
    public void stop(UUID actor,BiFunction<Object,Object,Object> handler){handlers.remove(actor,handler);}
    @Override public void close(){handlers.clear();if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Skewer sound reset rejected");installed.set(false);}
    public static final class EntitySound {
        @Advice.OnMethodEnter(skipOn=Advice.OnNonDefaultValue.class) public static boolean enter(@Advice.FieldValue("uuid") UUID actor,@Advice.Argument(0) Object sound,@Advice.Argument(1) float volume,@Advice.Argument(2) float pitch){return SkewerEatingSoundBridge.play(actor,sound,volume,pitch);}
    }
    public static final class LevelSound {
        // Only chewing has a private replacement. Preserve vanilla recipients for both completion sounds.
        @Advice.OnMethodEnter public static void enter(@Advice.Argument(value=4,readOnly=false,typing=Assigner.Typing.DYNAMIC) Object sound){
            sound=SkewerEatingSoundBridge.completion(sound);
        }
    }
    public static final class ConsumeScope {
        @Advice.OnMethodEnter public static Object enter(@Advice.Argument(1) Object actor){return SkewerEatingSoundBridge.begin(actor);}
        @Advice.OnMethodExit(onThrowable=Throwable.class) public static void exit(@Advice.Enter Object old){if(old==null)SkewerEatingSoundBridge.consumer.remove();else SkewerEatingSoundBridge.consumer.set(old);}
    }
    public static final class EmitScope {
        @Advice.OnMethodEnter public static Object enter(@Advice.Argument(1) Object actor){return SkewerEatingSoundBridge.beginEmit(actor);}
        @Advice.OnMethodExit(onThrowable=Throwable.class) public static void exit(@Advice.Enter Object old){if(old==null)SkewerEatingSoundBridge.emitter.remove();else SkewerEatingSoundBridge.emitter.set(old);}
    }
}
