package com.dirges.kaleidoscope.grilling.oil;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** 1.21 fluid scan adapter. Changes only specific native motion/breath/path call sites. */
public final class LegacyOilPhysics implements OilPhysics {
    static final String RUNTIME="net.kaleidoscope.lib.gameplayadapter.LegacyOilRuntime";
    private static final String NATIVE=RUNTIME.replace('.','/');
    private static final Set<String> TARGETS=Set.of("net.minecraft.world.entity.Entity","net.minecraft.world.entity.LivingEntity","net.minecraft.world.entity.item.ItemEntity","net.minecraft.world.entity.ai.goal.FloatGoal","net.minecraft.world.level.material.FluidState","net.minecraft.world.level.pathfinder.WalkNodeEvaluator","net.minecraft.world.level.pathfinder.SwimNodeEvaluator","net.minecraft.world.level.pathfinder.PathfindingContext");
    private final Class<?> runtime;
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private boolean active,closed;
    public LegacyOilPhysics(Map<String,NativeOilRegistry.Pair> pairs){
        var targets=new HashSet<>(TARGETS);if(!NativeGameplay.bridge().revision().startsWith("v1_21"))targets.add("net.minecraft.world.entity.EntityFluidInteraction");
        try{
            var server=Class.forName("net.minecraft.world.entity.Entity").getClassLoader();
            Class<?> found;try{found=Class.forName(RUNTIME,false,server);}catch(ClassNotFoundException absent){
                var bytes=NativeGameplay.bridge().legacyOilRuntimeBytecode();var locator=new ClassFileLocator.Compound(ClassFileLocator.Simple.of(RUNTIME,bytes),ClassFileLocator.ForClassLoader.of(server));
                found=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(RUNTIME).resolve(),locator).make().load(server,com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();
            }runtime=found;
            var values=new LinkedHashMap<String,Object[]>();pairs.forEach((key,pair)->values.put(key,new Object[]{pair.source(),pair.flowing()}));invoke("configure",Map.class,values);
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind legacy oil runtime",error);}
        Instrumentation agent=null;ResettableClassFileTransformer installed=null;
        try{
            agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);
            var failure=new AtomicReference<Throwable>();var applied=java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
            for(String target:targets)Class.forName(target,false,Class.forName("net.minecraft.world.entity.Entity").getClassLoader());
            installed=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
            .with(new AgentBuilder.Listener.Adapter(){
                @Override public void onError(String name,ClassLoader loader,JavaModule module,boolean loaded,Throwable error){if(targets.contains(name))failure.compareAndSet(null,error);}
                @Override public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,JavaModule module,boolean loaded,DynamicType dynamic){synchronized(applied){applied.add(type.getName());}}
            }).type(namedOneOf(targets.toArray(String[]::new))).transform((builder,type,loader,module,domain)->visitor(builder,type.getName())).installOn(agent);
            if(failure.get()!=null||!applied.containsAll(targets))throw new IllegalStateException("Legacy oil hooks incomplete: "+applied,failure.get());
            instrumentation=agent;transformer=installed;
        }catch(Throwable failure){
            if(installed!=null)try{if(!installed.reset(agent,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))failure.addSuppressed(new IllegalStateException("Cannot restore partially installed oil hooks"));}catch(Throwable cleanup){failure.addSuppressed(cleanup);}
            try{invoke("drain");invoke("drainCaches");}catch(Throwable cleanup){failure.addSuppressed(cleanup);}
            throw new IllegalStateException("Cannot install legacy oil physics",failure);
        }
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder,String type){
        if (type.equals(NativeOilEntityPhysics.WALK) && CanvasOilPathHook.supports(builder.toTypeDescription()))
            builder = CanvasOilPathHook.visitor(builder, true);
        if(type.endsWith(".EntityFluidInteraction"))return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods().method(named("getTrackerFor").and(takesArguments(1)),(owner,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){
            @Override public void visitInsn(int opcode){if(opcode==Opcodes.ARETURN){super.visitVarInsn(Opcodes.ALOAD,1);super.visitVarInsn(Opcodes.ALOAD,0);super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,"tracker","(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",false);super.visitTypeInsn(Opcodes.CHECKCAST,"net/minecraft/world/entity/EntityFluidInteraction$Tracker");}super.visitInsn(opcode);}
        }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
        if(type.endsWith(".PathfindingContext"))return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods().constructor(takesArguments(2),(owner,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){
            @Override public void visitInsn(int opcode){if(opcode==Opcodes.RETURN){super.visitVarInsn(Opcodes.ALOAD,0);super.visitVarInsn(Opcodes.ALOAD,2);super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,"context","(Ljava/lang/Object;Ljava/lang/Object;)V",false);}super.visitInsn(opcode);}
        }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
        boolean fluid=type.endsWith(".FluidState"),entity=type.endsWith(".Entity"),living=type.endsWith(".LivingEntity"),path=type.endsWith("NodeEvaluator");
        net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatcher.Junction<net.momirealms.craftengine.libraries.bytebuddy.description.method.MethodDescription> names=fluid?named("is").and(takesArgument(0,named("net.minecraft.tags.TagKey"))):entity?namedOneOf("updateInWaterStateAndDoFluidPushing","updateFluidInteraction","updateSwimming","isVisuallyCrawling"):living?namedOneOf("baseTick","travel","travelInFluid","aiStep","shouldTravelInFluid"):path?isMethod():type.endsWith("FloatGoal")?named("canUse"):named("tick");
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods().method(names,(owner,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){
            boolean breath=living&&method.getName().equals("baseTick");
            @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean itf){
                if(!fluid){
                    String hook=null,signature=null;
                    if(owner.startsWith("net/minecraft/world/entity/")&&opcode==Opcodes.INVOKEVIRTUAL){
                        if(name.equals("isInWater")&&desc.equals("()Z")&&!breath){hook="water";signature="(Ljava/lang/Object;)Z";}
                        if(name.equals("isUnderWater")&&desc.equals("()Z")&&!breath){hook="underwater";signature="(Ljava/lang/Object;)Z";}
                        if(name.equals("getFluidHeight")&&desc.equals("(Lnet/minecraft/tags/TagKey;)D")&&!breath){hook="height";signature="(Ljava/lang/Object;Ljava/lang/Object;)D";}
                        if(name.equals("isEyeInFluid")&&desc.equals("(Lnet/minecraft/tags/TagKey;)Z")&&breath){hook="eyeIn";signature="(Ljava/lang/Object;Ljava/lang/Object;)Z";}
                        if(name.equals("canBreatheUnderwater")&&desc.equals("()Z")&&breath){hook="breathe";signature="(Ljava/lang/Object;)Z";}
                    }
                    if(owner.equals("net/minecraft/world/level/material/FluidState")&&name.equals("is")&&desc.equals("(Lnet/minecraft/tags/TagKey;)Z")&&!breath){hook="tagged";signature="(Ljava/lang/Object;Ljava/lang/Object;)Z";}
                    if(path&&name.equals("isPathfindable")&&desc.equals("(Lnet/minecraft/world/level/pathfinder/PathComputationType;)Z")){hook="pathfindable";signature="(Ljava/lang/Object;Ljava/lang/Object;)Z";}
                    if(hook!=null){super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,hook,signature,false);return;}
                }
                super.visitMethodInsn(opcode,owner,name,desc,itf);
                if(breath&&((owner.equals("net/minecraft/world/effect/MobEffectUtil")&&(name.equals("hasWaterBreathing")||name.equals("shouldEffectsRefillAirsupply")))||name.equals("dismountsUnderwater"))){super.visitVarInsn(Opcodes.ALOAD,0);super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,name.equals("dismountsUnderwater")?"dismount":"refill","(ZLjava/lang/Object;)Z",false);}
            }
            @Override public void visitInsn(int opcode){
                if(opcode==Opcodes.IRETURN){
                    if(fluid){super.visitVarInsn(Opcodes.ALOAD,0);super.visitVarInsn(Opcodes.ALOAD,1);super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,"privateTag","(ZLjava/lang/Object;Ljava/lang/Object;)Z",false);}
                    if(entity&&(method.getName().equals("updateInWaterStateAndDoFluidPushing")||method.getName().equals("updateFluidInteraction"))){super.visitVarInsn(Opcodes.ALOAD,0);super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,"scan","(Ljava/lang/Object;)V",false);}
                    if(living&&method.getName().equals("shouldTravelInFluid")){super.visitVarInsn(Opcodes.ALOAD,0);super.visitVarInsn(Opcodes.ALOAD,1);super.visitMethodInsn(Opcodes.INVOKESTATIC,NATIVE,"travel","(ZLjava/lang/Object;Ljava/lang/Object;)Z",false);}
                }
                super.visitInsn(opcode);
            }
        }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
    }
    private Object invoke(String name){return invoke(name,null,null);}
    private Object invoke(String name,Class<?> argument,Object value){try{Method method=argument==null?runtime.getMethod(name):runtime.getMethod(name,argument);return argument==null?method.invoke(null):method.invoke(null,value);}catch(ReflectiveOperationException error){throw new IllegalStateException("Legacy oil runtime "+name+" failed",error);}}
    public void bindPathStates(Collection<?> values){invoke("paths",Collection.class,values);}
    public void enabled(boolean value){active=value&&!closed;invoke("enabled",boolean.class,active);}
    public boolean ready(){return active&&!closed;}
    @SuppressWarnings("unchecked") public void close(){
        if(closed)return;closed=true;active=false;var touched=(Map<org.bukkit.entity.Entity,Object[]>)invoke("drain");
        if(!transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Cannot restore legacy oil native methods");
        touched.forEach((entity,tags)->{Runnable clear=()->{try{runtime.getMethod("clear",org.bukkit.entity.Entity.class,Object[].class).invoke(null,entity,tags);}catch(ReflectiveOperationException failure){throw new IllegalStateException("Cannot clear legacy oil scan",failure);}};
            if(org.bukkit.Bukkit.isOwnedByCurrentRegion(entity))clear.run();else{var engine=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(engine!=null&&engine.isEnabled())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(engine,task->clear.run(),null);}});
        var caches=(Map<org.bukkit.entity.Entity,Object>)invoke("drainCaches");caches.forEach((entity,cache)->{Runnable clear=()->{try{runtime.getMethod("clearCache",Object.class).invoke(null,cache);}catch(ReflectiveOperationException failure){throw new IllegalStateException("Cannot clear legacy oil path cache",failure);}};if(org.bukkit.Bukkit.isOwnedByCurrentRegion(entity))clear.run();else{var engine=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(engine!=null&&engine.isEnabled())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(engine,task->clear.run(),null);}});
    }
}
