package net.kaleidoscope.lib.gameplayadapter;

import java.lang.instrument.Instrumentation;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

final class LegacyRegistryHooks implements AutoCloseable {
    private static final String DISPATCH="net.kaleidoscope.lib.gameplayadapter.RegistrySyncDispatch";
    private final Instrumentation agent;
    private final ResettableClassFileTransformer transformer;
    private final Class<?> dispatch;
    LegacyRegistryHooks(BiPredicate<String,Object> callback){
        try{
            ClassLoader server=net.minecraft.network.Connection.class.getClassLoader();
            Class<?> helper;
            try{helper=Class.forName(DISPATCH,false,server);}catch(ClassNotFoundException missing){
                byte[] bytes;try(var stream=getClass().getResourceAsStream("RegistrySyncDispatch.class")){if(stream==null)throw new IllegalStateException("Missing registry dispatcher");bytes=stream.readAllBytes();}
                var locator=new ClassFileLocator.Compound(ClassFileLocator.Simple.of(DISPATCH,bytes),ClassFileLocator.ForClassLoader.of(server));
                helper=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(DISPATCH).resolve(),locator).make().load(server,ClassLoadingStrategy.Default.INJECTION).getLoaded();
            }
            dispatch=helper;
            dispatch.getMethod("bind",BiPredicate.class).invoke(null,callback);
        }catch(Exception error){throw new IllegalStateException("Cannot bind native configuration barrier",error);}
        Instrumentation found;
        try{found = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);}
        catch(Throwable failure){bind(null);throw new IllegalStateException("Cannot attach native configuration instrumentation",failure);}
        agent=found;
        var failed=new AtomicReference<Throwable>();var applied=java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
        var targets=Set.of("net.minecraft.server.network.ServerConfigurationPacketListenerImpl","net.minecraft.server.network.ServerGamePacketListenerImpl");
        ResettableClassFileTransformer installed=null;
        try{
            for(String target:targets)Class.forName(target,false,net.minecraft.network.Connection.class.getClassLoader());
            installed=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(new AgentBuilder.Listener.Adapter(){
                    @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){if(targets.contains(name))failed.compareAndSet(null,error);}
                    @Override public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){applied.add(type.getName());}
                }).type(namedOneOf(targets.toArray(String[]::new))).transform((builder,type,loader,module,domain)->visitor(builder,type.getName())).installOn(agent);
            if(failed.get()!=null||!applied.containsAll(targets))throw new IllegalStateException("Native configuration hooks incomplete: "+applied,failed.get());
            transformer=installed;
        }catch(Throwable failure){if(installed!=null)installed.reset(agent,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);bind(null);throw new IllegalStateException("Cannot install native configuration hooks",failure);}
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder,String type){
        if(type.endsWith("ServerGamePacketListenerImpl"))return builder.visit(Advice.to(Acknowledged.class).on(named("handleConfigurationAcknowledged").and(takesArguments(1))));
        return builder.visit(Advice.to(Starting.class).on(named("startConfiguration").and(takesArguments(0))))
            .visit(Advice.to(Finishing.class).on(named("handleConfigurationFinished").and(takesArguments(1))));
    }
    public static class Starting {
        @Advice.OnMethodEnter(skipOn=Advice.OnNonDefaultValue.class) public static boolean enter(@Advice.This Object listener){return RegistrySyncDispatch.call("start",listener);}
    }
    public static class Finishing {
        @Advice.OnMethodEnter(skipOn=Advice.OnNonDefaultValue.class) public static boolean enter(@Advice.This Object listener){return RegistrySyncDispatch.call("finish",listener);}
    }
    public static class Acknowledged {
        @Advice.OnMethodExit public static void exit(@Advice.This Object listener){RegistrySyncDispatch.call("acknowledged",listener);}
    }
    private void bind(BiPredicate<String,Object> callback){try{dispatch.getMethod("bind",BiPredicate.class).invoke(null,callback);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    public void close(){bind(null);if(!transformer.reset(agent,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Cannot restore native configuration methods");}
}
