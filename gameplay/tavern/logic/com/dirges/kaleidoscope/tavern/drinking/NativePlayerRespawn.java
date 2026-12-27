package com.dirges.kaleidoscope.tavern.drinking;

import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import java.lang.instrument.Instrumentation;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Folia's async completion and the legacy player-clone path have different native entry points. */
final class NativePlayerRespawn implements AutoCloseable {
    static final String TARGET="net.minecraft.server.level.ServerPlayer",BRIDGE="com.dirges.kaleidoscope.tavern.drinking.RespawnPlayerAdapter";
    private final AtomicReference<Consumer<Object>> handlers;
    private final Consumer<Object> handler;
    private final AtomicBoolean installed;
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private boolean closed;
    @SuppressWarnings("unchecked") NativePlayerRespawn(ClassLoader pluginLoader,Consumer<Object> handler){
        this.handler=handler;
        try{
            Class<?> player=Class.forName(TARGET),reason=Class.forName("org.bukkit.event.player.PlayerRespawnEvent$RespawnReason");
            if(player.getDeclaredMethod("restoreFrom",player,boolean.class).getReturnType()!=void.class)throw new IllegalStateException("Native respawn signature changed");
            Class<?> bridge;try{bridge=Class.forName(BRIDGE,false,player.getClassLoader());}
            catch(ClassNotFoundException absent){var locator=com.dirges.kaleidoscope.runtime.util.BridgeBytecode.locator(pluginLoader);bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(BRIDGE).resolve(),locator).make().load(player.getClassLoader(),com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
            handlers=(AtomicReference<Consumer<Object>>)bridge.getField("handler").get(null);installed=(AtomicBoolean)bridge.getField("installed").get(null);
            if(handlers.get()!=null)throw new IllegalStateException("A player respawn callback is already active");
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind native player respawn",error);}
        Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
        if(!installed.compareAndSet(false,true))throw new IllegalStateException("A player respawn transformer is already installed");
        var failure=new AtomicReference<Throwable>();var changed=new AtomicInteger();
        transformer=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
            .with(new AgentBuilder.Listener.Adapter(){
                @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){if(name.equals(TARGET))failure.compareAndSet(null,error);}
                @Override public void onTransformation(TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){if(type.getName().equals(TARGET))changed.incrementAndGet();}
            }).type(named(TARGET)).transform((builder,type,loader,module,domain)->visitor(builder)).installOn(instrumentation);
        if(failure.get()!=null||changed.get()!=1){if(transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))installed.set(false);throw new IllegalStateException("Native player respawn hook incomplete",failure.get());}
        if(!handlers.compareAndSet(null,handler)){if(transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))installed.set(false);throw new IllegalStateException("Player respawn callback changed during installation");}
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){return builder
        .visit(Advice.to(CompletionAdvice.class).on(named("respawn").and(takesArguments(3)).and(takesArgument(0,Consumer.class)).and(takesArgument(1,named("org.bukkit.event.player.PlayerRespawnEvent$RespawnReason"))).and(takesArgument(2,boolean.class))))
        .visit(Advice.to(CloneAdvice.class).on(named("restoreFrom").and(takesArguments(2)).and(takesArgument(0,named(TARGET))).and(takesArgument(1,boolean.class))));}
    public static final class CompletionAdvice {
        @Advice.OnMethodEnter public static void enter(@Advice.Argument(value=0,readOnly=false) Consumer<Object> callback){callback=RespawnPlayerAdapter.wrap(callback);}
    }
    public static final class CloneAdvice {
        @Advice.OnMethodExit public static void exit(@Advice.This Object actor){RespawnPlayerAdapter.restored(actor);}
    }
    @Override public void close(){if(closed)return;closed=true;handlers.compareAndSet(handler,null);if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Could not restore player respawn methods");installed.set(false);}
}
