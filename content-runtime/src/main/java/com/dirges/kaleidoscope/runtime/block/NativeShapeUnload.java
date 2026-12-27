package com.dirges.kaleidoscope.runtime.block;

import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.scaffold.TypeValidation;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Supplier;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** CE clears shape delegates before the public reload event, so restore native flags before unload. */
public final class NativeShapeUnload implements AutoCloseable {
    private final UUID id=UUID.randomUUID();
    private final Method unregister;
    private final Runnable restore;
    private boolean closed;
    public NativeShapeUnload(Runnable... restores){
        var callbacks=List.of(restores);
        restore=()->{
            RuntimeException failure=null;
            for(var callback:callbacks)try{callback.run();}catch(RuntimeException error){if(failure==null)failure=new IllegalStateException("Cannot restore addon shape delegates");failure.addSuppressed(error);}
            if(failure!=null)throw failure;
        };
        try{
            if(BukkitBlockManager.class.getDeclaredMethod("unload").getReturnType()!=void.class)throw new IllegalStateException("CE block unload signature changed");
            var loader=BukkitBlockManager.class.getClassLoader();String name="com.dirges.kaleidoscope.runtime.block.NativeShapeUnloadBridge";Class<?> bridge;
            try{bridge=Class.forName(name,false,loader);}catch(ClassNotFoundException missing){var locator=com.dirges.kaleidoscope.runtime.util.BridgeBytecode.locator(getClass().getClassLoader());bridge=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(name).resolve(),locator).make().load(loader,com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
            unregister=bridge.getMethod("unregister",UUID.class);
            bridge.getMethod("register",UUID.class,Runnable.class,Supplier.class).invoke(null,id,restore,(Supplier<AutoCloseable>)Control::new);
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot register CE shape cleanup",error);}
    }
    @Override public synchronized void close(){if(closed)return;restore.run();try{unregister.invoke(null,id);closed=true;}catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot unregister CE shape cleanup",error);}}
    private static final class Control implements AutoCloseable {
        private final Instrumentation instrumentation;
        private final ResettableClassFileTransformer transformer;
        Control(){
            Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
            var failure=new AtomicReference<Throwable>();var changed=new AtomicInteger();
            // Preserve CE's existing TYPE_USE annotations even when an older JetBrains jar is visible.
            transformer=new AgentBuilder.Default(new ByteBuddy().with(TypeValidation.DISABLED)).disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION).with(new AgentBuilder.Listener.Adapter(){
                @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){failure.compareAndSet(null,error);}
                @Override public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){changed.incrementAndGet();}
            }).type(named(BukkitBlockManager.class.getName())).transform((builder,type,loader,module,domain)->builder.visit(Advice.to(BeforeUnload.class).on(named("unload").and(takesArguments(0))))).installOn(instrumentation);
            if(failure.get()!=null||changed.get()!=1){transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);throw new IllegalStateException("CE shape unload hook incomplete",failure.get());}
        }
        @Override public void close(){if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("CE shape unload reset rejected");}
    }
    public static final class BeforeUnload {
        @Advice.OnMethodEnter public static void enter(){NativeShapeUnloadBridge.beforeUnload();}
    }
}
