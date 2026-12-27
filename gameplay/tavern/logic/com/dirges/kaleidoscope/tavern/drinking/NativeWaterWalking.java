package com.dirges.kaleidoscope.tavern.drinking;

import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import java.lang.instrument.Instrumentation;
import java.util.UUID;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.*;
import java.util.function.BiFunction;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

public final class NativeWaterWalking implements AutoCloseable {
    static final String TARGET="net.minecraft.world.entity.Entity",BRIDGE="com.dirges.kaleidoscope.tavern.drinking.WaterWalkingBridge";
    private final ConcurrentMap<UUID,BiFunction<Object,Object,Object>> handlers;
    private final BiFunction<Object,Object,Object> handler;
    private final AtomicBoolean installed;
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private volatile boolean closed;
    @SuppressWarnings("unchecked") public NativeWaterWalking(ClassLoader pluginLoader,BiFunction<Object,Object,Object> handler) {
        this.handler=handler;
        try {
            Class<?> actor=Class.forName(TARGET),vector=Class.forName("net.minecraft.world.phys.Vec3");
            if(actor.getDeclaredMethod("collide",vector).getReturnType()!=vector||actor.getDeclaredField("uuid").getType()!=UUID.class)throw new IllegalStateException("Incompatible native collision method/UUID field");
            Class<?> bridge;
            try{bridge=Class.forName(BRIDGE,false,actor.getClassLoader());}
            catch(ClassNotFoundException absent){var locator=com.dirges.kaleidoscope.runtime.util.BridgeBytecode.locator(pluginLoader);bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(BRIDGE).resolve(),locator).make().load(actor.getClassLoader(),com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
            handlers=(ConcurrentMap<UUID,BiFunction<Object,Object,Object>>)bridge.getField("handlers").get(null);
            installed=(AtomicBoolean)bridge.getField("installed").get(null);
            if(!handlers.isEmpty())throw new IllegalStateException("A water walking callback is already active");
        } catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind native water walking",error);}
        Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
        if(!installed.compareAndSet(false,true))throw new IllegalStateException("An entity water collision transformer is already installed");
        var failure=new AtomicReference<Throwable>();var applied=new AtomicInteger();
        transformer=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
            .with(new AgentBuilder.Listener.Adapter(){
                @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){if(name.equals(TARGET))failure.compareAndSet(null,error);}
                @Override public void onTransformation(TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){if(type.getName().equals(TARGET))applied.incrementAndGet();}
            }).type(named(TARGET)).transform((builder,type,loader,module,domain)->visitor(builder)).installOn(instrumentation);
        if(failure.get()!=null||applied.get()!=1){if(transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))installed.set(false);throw new IllegalStateException("Native water collision hook was not installed",failure.get());}
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){return builder.visit(Advice.to(CollisionAdvice.class).on(named("collide").and(takesArguments(1)).and(takesArgument(0,named("net.minecraft.world.phys.Vec3")))));}
    public void active(UUID id,boolean value){if(!closed&&value){handlers.put(id,handler);if(closed)handlers.remove(id,handler);}else handlers.remove(id,handler);}
    public void disableAll(){handlers.entrySet().removeIf(entry->entry.getValue()==handler);}
    public static final class CollisionAdvice {
        @Advice.OnMethodExit public static void exit(@Advice.This Object actor,@Advice.FieldValue("uuid") UUID id,
                @Advice.Return(readOnly=false,typing=Assigner.Typing.DYNAMIC) Object movement){movement=WaterWalkingBridge.adjust(id,actor,movement);}
    }
    public boolean ready(){return !closed;}
    @Override public void close(){if(closed)return;closed=true;disableAll();if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Could not restore entity collision");installed.set(false);}
}
