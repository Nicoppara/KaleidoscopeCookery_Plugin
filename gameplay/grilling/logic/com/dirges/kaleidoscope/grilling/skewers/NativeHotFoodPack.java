package com.dirges.kaleidoscope.grilling.skewers;

import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.scaffold.TypeValidation;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import java.lang.instrument.Instrumentation;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** The public cache event precedes generated models, and the generation event follows ZIP creation. */
public final class NativeHotFoodPack implements AutoCloseable {
    static final String TARGET="net.momirealms.craftengine.core.pack.AbstractPackManager$WorkflowRun";
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private final AtomicReference<Consumer<Object>> shared;
    private final Consumer<Object> callback;
    @SuppressWarnings("unchecked") public NativeHotFoodPack(Consumer<Object> callback){
        this.callback=callback;
        ClassLoader targetLoader;
        try{
            Class<?> target=Class.forName(TARGET);targetLoader=target.getClassLoader();target.getMethod("generate",Class.forName("net.momirealms.craftengine.core.pack.PackGenerationOptions"));target.getMethod("loadZip",String.class);target.getMethod("generatedPackPath");
            var loader=Class.forName("net.minecraft.world.entity.Entity").getClassLoader();String name=HotFoodPackBridge.class.getName();Class<?> bridge;
            try{bridge=Class.forName(name,false,loader);}catch(ClassNotFoundException absent){var locator=com.dirges.kaleidoscope.runtime.util.BridgeBytecode.locator(getClass().getClassLoader());bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(name).resolve(),locator).make().load(loader,com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
            shared=(AtomicReference<Consumer<Object>>)bridge.getField("handler").get(null);
        }catch(ReflectiveOperationException error){throw new IllegalStateException("CE pack workflow signatures changed",error);}
        Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
        if(!shared.compareAndSet(null,callback))throw new IllegalStateException("Hot food pack callback already installed");
        var failure=new AtomicReference<Throwable>();var transformed=new AtomicInteger();
        try{transformer=new AgentBuilder.Default(new ByteBuddy().with(TypeValidation.DISABLED)).disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(new AgentBuilder.Listener.Adapter(){
                    @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){if(name.equals(TARGET))failure.compareAndSet(null,error);}
                    @Override public void onTransformation(TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){if(type.getName().equals(TARGET))transformed.incrementAndGet();}
                }).type(named(TARGET),is(targetLoader)).transform((builder,type,loader,module,domain)->visitor(builder)).installOn(instrumentation);
        }catch(RuntimeException|Error error){shared.compareAndSet(callback,null);throw error;}
        if(failure.get()!=null||transformed.get()!=1){shared.compareAndSet(callback,null);transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);throw new IllegalStateException("CE hot food model hook incomplete",failure.get());}
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){return builder.visit(Advice.to(Generated.class).on(named("generate").or(named("loadZip")).and(takesArguments(1))));}
    public static final class Generated {@Advice.OnMethodExit public static void exit(@Advice.This Object context){HotFoodPackBridge.apply(context);}}
    @Override public void close(){shared.compareAndSet(callback,null);if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Cannot restore CE pack workflow");}
}
