package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.util.BridgeBytecode;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.scaffold.TypeValidation;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import org.bukkit.Bukkit;
import java.lang.instrument.Instrumentation;
import java.util.concurrent.atomic.*;
import java.util.function.Function;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** CE's definition-less vanilla fallback has no configurable per-recipe remainder. */
public final class NativeSkewerBookRemainder implements AutoCloseable {
    private static final String CURRENT="net.momirealms.craftengine.bukkit.item.recipe.RecipeConversions";
    private static final boolean modern=CraftEngine.class.getClassLoader().getResource(CURRENT.replace('.','/')+".class")!=null;
    private static final String METHOD=modern?"remainder":"craftingRemainer";
    public static final String TARGET=modern?CURRENT:"net.momirealms.craftengine.bukkit.nms."+com.dirges.kaleidoscope.runtime.util.NativeGameplay.craftEngineRevision()+".recipe.RecipeHelper";
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private final ClassLoader serverLoader;
    private final Function<Object, Object> remainder;
    public NativeSkewerBookRemainder(Function<Object, Object> remainder){
        this.remainder = remainder;
        Class<?> helper;
        try{
            helper=Class.forName(TARGET,false,CraftEngine.class.getClassLoader());
            var stack=modern?Object.class:Class.forName("net.minecraft.world.item.ItemStack");
            var method=helper.getDeclaredMethod(METHOD,net.momirealms.craftengine.core.util.Key.class,stack);
            if(!java.lang.reflect.Modifier.isStatic(method.getModifiers())||method.getReturnType()!=stack)throw new NoSuchMethodException("Unexpected remainder signature");
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Unsupported CE native recipe remainder binding",error);}
        serverLoader = net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy.CLASS.getClassLoader();
        Class<?> registry = ServerHookManager.ensureRegistryInjected(serverLoader);
        try {
            if (Class.forName(registry.getName(), false, helper.getClassLoader()) != registry) {
                throw new IllegalStateException("CE and server hook registries differ");
            }
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("CE cannot resolve the server hook registry", missing);
        }
        Instrumentation agent;agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);instrumentation=agent;
        var failure=new AtomicReference<Throwable>();var installed=new AtomicBoolean();
        // Preserve CE's shipped generic annotations; the JVM still verifies the transformed class.
        transformer=new AgentBuilder.Default(new ByteBuddy().with(TypeValidation.DISABLED)).disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(new AgentBuilder.Listener.Adapter(){
                    @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){failure.compareAndSet(null,error);}
                    @Override public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType dynamicType){installed.set(true);}
                }).type(named(TARGET),is(helper.getClassLoader()))
                .transform((builder,type,loader,module,domain)->builder.visit(Advice.to(RemainderAdvice.class,BridgeBytecode.locator(getClass().getClassLoader())).on(named(METHOD).and(isStatic()).and(takesArguments(2)))))
                .installOn(instrumentation);
        if(failure.get()!=null||!installed.get()){transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);throw new IllegalStateException("Native skewer recording remainder was not installed",failure.get());}
        try {
            ServerHookManager.bind(serverLoader, "grilling:book_remainder", remainder);
        } catch (RuntimeException | Error bindingFailure) {
            transformer.reset(instrumentation, AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);
            throw bindingFailure;
        }
    }
    @Override public void close(){
        ServerHookManager.unbind(serverLoader, "grilling:book_remainder", remainder);
        if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Native skewer recording remainder reset rejected");}
    public static final class RemainderAdvice {
        @Advice.OnMethodEnter(skipOn=Advice.OnNonDefaultValue.class) @SuppressWarnings({"rawtypes","unchecked"})
        public static Object enter(@Advice.Argument(0) Object recipe,@Advice.Argument(1) Object stack){
            if(recipe==null||!"kaleidoscope_grilling:record_skewer_recipe".equals(recipe.toString()))return null;
            Object callback = ServerCallbackRegistry.get("grilling:book_remainder");
            return callback instanceof Function handler?handler.apply(stack):null;
        }
        @Advice.OnMethodExit
        public static void exit(@Advice.Enter Object remainder,@Advice.Return(readOnly=false,typing=Assigner.Typing.DYNAMIC) Object result){if(remainder!=null)result=remainder;}
    }
}
