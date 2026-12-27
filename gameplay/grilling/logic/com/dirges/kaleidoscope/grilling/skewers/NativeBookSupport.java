package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.util.BridgeBytecode;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.ObjLongConsumer;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.scaffold.TypeValidation;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** One native neighbor-shape notification, after the unchanged core method succeeds. */
public final class NativeBookSupport implements AutoCloseable {
    static final String TARGET="net.minecraft.world.level.redstone.NeighborUpdater",BRIDGE="com.dirges.kaleidoscope.grilling.skewers.BookSupportBridge";
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private final Field callbacks,worlds,pack;
    private final AtomicBoolean installed;
    private final ObjLongConsumer<Object>[] handlers;
    private boolean closed;
    @SuppressWarnings("unchecked") public NativeBookSupport(ClassLoader pluginLoader,RecipeBookSupports index){
        boolean claimed=false;
        try{
            var target=Class.forName(TARGET);Class<?> level=Class.forName("net.minecraft.world.level.LevelAccessor"),side=Class.forName("net.minecraft.core.Direction"),pos=Class.forName("net.minecraft.core.BlockPos"),state=Class.forName("net.minecraft.world.level.block.state.BlockState");
            var method=target.getMethod("executeShapeUpdate",level,side,pos,pos,state,int.class,int.class);if(!Modifier.isStatic(method.getModifiers())||method.getReturnType()!=void.class)throw new IllegalStateException("Native neighbor shape signature changed");
            if(!Arrays.stream(side.getEnumConstants()).map(value->((Enum<?>)value).name()).toList().equals(List.of("DOWN","UP","NORTH","SOUTH","WEST","EAST")))throw new IllegalStateException("Native direction order changed");
            Class<?> bridge;try{bridge=Class.forName(BRIDGE,false,target.getClassLoader());}catch(ClassNotFoundException absent){var locator=BridgeBytecode.locator(pluginLoader);bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(BRIDGE).resolve(),locator).make().load(target.getClassLoader(),com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
            callbacks=bridge.getField("callbacks");worlds=bridge.getField("worlds");pack=bridge.getField("pack");installed=(AtomicBoolean)bridge.getField("installed").get(null);
            if(!installed.compareAndSet(false,true))throw new IllegalStateException("Book support hook already installed");
            claimed=true;
            handlers=(ObjLongConsumer<Object>[])new ObjLongConsumer<?>[6];for(int direction=0;direction<6;direction++){int expected=direction;handlers[direction]=(world,position)->index.shape(world,position,expected);}
            pack.set(null,MethodHandles.lookup().unreflect(pos.getMethod("asLong")).asType(MethodType.methodType(long.class,Object.class)));worlds.set(null,index.worlds());((AtomicBoolean)bridge.getField("failed").get(null)).set(false);
        }catch(ReflectiveOperationException error){if(claimed)clear();throw new IllegalStateException("Cannot bind native book support",error);}catch(RuntimeException|Error error){if(claimed)clear();throw error;}
        Instrumentation agent;try{agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);}catch(RuntimeException|Error error){clear();throw error;}instrumentation=agent;
        var failure=new AtomicReference<Throwable>();var changed=new AtomicBoolean();
        try{transformer=new AgentBuilder.Default(new ByteBuddy().with(TypeValidation.DISABLED)).disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
            .with(new AgentBuilder.Listener.Adapter(){
                @Override public void onError(String name,ClassLoader loader,net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule module,boolean loaded,Throwable error){failure.compareAndSet(null,error);}
                @Override public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule module,boolean loaded,DynamicType dynamic){changed.set(true);}
            }).type(named(TARGET)).transform((builder,type,loader,module,domain)->visitor(builder)).installOn(agent);}catch(RuntimeException|Error error){clear();throw error;}
        if(failure.get()!=null||!changed.get()){try{transformer.reset(agent,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);}finally{clear();}throw new IllegalStateException("Book support native hook failed",failure.get());}
        try{callbacks.set(null,handlers);}catch(ReflectiveOperationException error){try{transformer.reset(agent,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);}finally{clear();}throw new IllegalStateException(error);}
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){return builder.visit(Advice.to(ShapeAdvice.class).on(named("executeShapeUpdate").and(isStatic()).and(takesArguments(7))));}
    public static final class ShapeAdvice {
        @Advice.OnMethodExit public static void exit(@Advice.Argument(0) Object world,@Advice.Argument(1) Object direction,@Advice.Argument(2) Object target){BookSupportBridge.changed(world,direction,target);}
    }
    private void clear(){try{callbacks.set(null,null);worlds.set(null,Set.of());pack.set(null,null);installed.set(false);}catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot clear native book support",error);}}
    @Override public synchronized void close(){if(closed)return;closed=true;clear();if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Could not restore native neighbor support");}
}
