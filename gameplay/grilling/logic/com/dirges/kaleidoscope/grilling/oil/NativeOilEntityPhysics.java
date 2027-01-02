package com.dirges.kaleidoscope.grilling.oil;

import com.dirges.kaleidoscope.runtime.util.BridgeBytecode;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Extend the core's existing fluid scan; private tracker keys never enter registry/network tag sets. */
public final class NativeOilEntityPhysics implements OilPhysics {
    static final String ENTITY="net.minecraft.world.entity.Entity",INTERACTION="net.minecraft.world.entity.EntityFluidInteraction",ITEM="net.minecraft.world.entity.item.ItemEntity",LIVING="net.minecraft.world.entity.LivingEntity",FLOAT="net.minecraft.world.entity.ai.goal.FloatGoal",WALK="net.minecraft.world.level.pathfinder.WalkNodeEvaluator",PATH_CONTEXT="net.minecraft.world.level.pathfinder.PathfindingContext",BRIDGE="com.dirges.kaleidoscope.grilling.oil.NativeOilEntityBridge",ITEM_BRIDGE="com.dirges.kaleidoscope.grilling.oil.NativeOilItemBridge",LIVING_BRIDGE="com.dirges.kaleidoscope.grilling.oil.NativeOilLivingBridge",MOTION_BRIDGE="com.dirges.kaleidoscope.grilling.oil.NativeOilMotionBridge",PATH_BRIDGE="com.dirges.kaleidoscope.grilling.oil.NativeOilPathBridge";
    record Bound(Map<Object,Object> types,Object[] tags,MethodHandle factory,MethodHandle height,MethodHandle fluidType,MethodHandle push,MethodHandle pushed,MethodHandle vehicle,MethodHandle fallGet,MethodHandle fallSet,MethodHandle trackers,MethodHandle currents,Class<?> boat){ }
    record ItemBound(Map<Object,Object> groups,Set<Object> oils,MethodHandle interaction,MethodHandle trackers,MethodHandle height,MethodHandle fluidType,MethodHandle buoyancy,MethodHandle box,MethodHandle world,MethodHandle newPos,MethodHandle setPos,MethodHandle getFluid,MethodHandle fluidHeight,MethodHandle fluidHolder,MethodHandle loaded,MethodHandle owned,MethodHandle[] bounds){ }
    record LivingBound(Map<Object,Object> types,MethodHandle world,MethodHandle eyeY,MethodHandle blockX,MethodHandle blockZ,MethodHandle alive,MethodHandle vehicle,MethodHandle boatUnderwater,MethodHandle entityBox,MethodHandle newPos,MethodHandle setPos,MethodHandle getFluid,MethodHandle fluidHeight,MethodHandle fluidHolder,MethodHandle loaded,MethodHandle owned,MethodHandle[] bounds,Class<?> boat){ }
    record MotionBound(Map<Object,Object> types,MethodHandle interaction,MethodHandle trackers,MethodHandle height,MethodHandle fluidType,MethodHandle holder,MethodHandle affected,MethodHandle stand,MethodHandle world,MethodHandle position,MethodHandle blockX,MethodHandle blockZ,MethodHandle loaded,MethodHandle owned,MethodHandle getFluid,MethodHandle threshold,MethodHandle addVelocity,MethodHandle nativeJump,MethodHandle eyes,MethodHandle sensitive,Class<?> living,Object rise,Object floatable){ }
    record PathBound(MethodHandle entries,MethodHandle level,MethodHandle blockX,MethodHandle blockZ,MethodHandle cacheOf,MethodHandle world){ }
    private final Class<?> bridge,itemBridge,livingBridge,motionBridge,pathBridge;
    private final Bound bound;
    private final PathBound paths;
    private final Instrumentation instrumentation;
    private final ResettableClassFileTransformer transformer;
    private final AtomicBoolean installed,active,failed;
    private final MethodHandle bukkit;
    private volatile boolean closed;
    static Bound resolve(Map<String,NativeOilRegistry.Pair> pairs)throws ReflectiveOperationException{
        if(!pairs.keySet().equals(Set.copyOf(NativeOilRegistry.IDS)))throw new IllegalArgumentException("All native oil types are required");
        Class<?> actor=Class.forName(ENTITY),interaction=Class.forName(INTERACTION),tracker=Class.forName(INTERACTION+"$Tracker"),accumulator=Class.forName(INTERACTION+"$CurrentAccumulator"),holder=Class.forName("net.minecraft.core.Holder"),fluid=Class.forName("net.minecraft.world.level.material.Fluid"),tag=Class.forName("net.minecraft.tags.TagKey"),key=Class.forName("net.minecraft.resources.ResourceKey"),id=Class.forName("net.minecraft.resources.Identifier");
        if(actor.getDeclaredMethod("updateFluidInteraction").getReturnType()!=boolean.class||actor.getDeclaredField("fluidInteraction").getType()!=interaction||actor.getField("fallDistance").getType()!=double.class)throw new IllegalStateException("Native oil entity signatures changed");
        if(interaction.getDeclaredMethod("getCurrentAccumulatorFor",holder).getReturnType()!=accumulator)throw new IllegalStateException("Native fluid accumulator signature changed");
        var values=new IdentityHashMap<Object,Object>();var tags=new ArrayList<Object>();String generation=UUID.randomUUID().toString();
        Object registry=Class.forName("net.minecraft.core.registries.Registries").getField("FLUID").get(null),fluids=Class.forName("net.minecraft.core.registries.BuiltInRegistries").getField("FLUID").get(null);
        var registryKey=Class.forName("net.minecraft.core.Registry").getMethod("getKey",Object.class);
        for(String name:NativeOilRegistry.IDS){var pair=pairs.get(name);if(pair==null||pair.source()==null||pair.flowing()==null)throw new IllegalArgumentException("Missing native oil pair "+name);
            if(!("kaleidoscope_grilling:"+name).equals(String.valueOf(registryKey.invoke(fluids,pair.source())))||!("kaleidoscope_grilling:flowing_"+name).equals(String.valueOf(registryKey.invoke(fluids,pair.flowing()))))throw new IllegalArgumentException("Wrong native oil registration "+name);
            Object location=id.getMethod("parse",String.class).invoke(null,"kaleidoscope_grilling:entity_"+name+"_"+generation),value=tag.getMethod("create",key,id).invoke(null,registry,location);tags.add(value);if(values.put(fluid.getMethod("builtInRegistryHolder").invoke(pair.source()),value)!=null||values.put(fluid.getMethod("builtInRegistryHolder").invoke(pair.flowing()),value)!=null)throw new IllegalArgumentException("Duplicate native oil object");}
        var lookup=MethodHandles.lookup();var constructor=accumulator.getDeclaredConstructor();constructor.setAccessible(true);
        Field list=interaction.getDeclaredField("fluidTrackers"),map=interaction.getDeclaredField("currentAccumulators"),height=tracker.getDeclaredField("height"),type=tracker.getDeclaredField("fluidType");for(var field:List.of(list,map,height,type))field.setAccessible(true);
        return new Bound(Collections.unmodifiableMap(values),tags.toArray(),lookup.unreflectConstructor(constructor).asType(MethodType.methodType(Object.class)),
            lookup.unreflectGetter(height).asType(MethodType.methodType(double.class,Object.class)),lookup.unreflectGetter(type).asType(MethodType.methodType(Object.class,Object.class)),
            lookup.unreflect(interaction.getMethod("applyCurrentTo",tag,actor,double.class)).asType(MethodType.methodType(void.class,Object.class,Object.class,Object.class,double.class)),
            lookup.unreflect(actor.getMethod("isPushedByFluid")).asType(MethodType.methodType(boolean.class,Object.class)),lookup.unreflect(actor.getMethod("getVehicle")).asType(MethodType.methodType(Object.class,Object.class)),
            lookup.unreflectGetter(actor.getField("fallDistance")).asType(MethodType.methodType(double.class,Object.class)),lookup.unreflectSetter(actor.getField("fallDistance")).asType(MethodType.methodType(void.class,Object.class,double.class)),
            lookup.unreflectGetter(list).asType(MethodType.methodType(Object.class,Object.class)),lookup.unreflectGetter(map).asType(MethodType.methodType(Object.class,Object.class)),Class.forName("net.minecraft.world.entity.vehicle.boat.AbstractBoat"));
    }
    static ItemBound resolveItems(Bound bound)throws ReflectiveOperationException{
        Class<?> actor=Class.forName(ENTITY),item=Class.forName(ITEM),fluid=Class.forName("net.minecraft.world.level.material.Fluid"),flow=Class.forName("net.minecraft.world.level.material.FlowingFluid"),level=Class.forName("net.minecraft.world.level.Level"),position=Class.forName("net.minecraft.core.BlockPos"),mutable=Class.forName("net.minecraft.core.BlockPos$MutableBlockPos"),state=Class.forName("net.minecraft.world.level.material.FluidState"),area=Class.forName("net.minecraft.world.phys.AABB");
        var groups=new IdentityHashMap<Object,Object>(bound.types);Method holder=fluid.getMethod("builtInRegistryHolder"),source=flow.getMethod("getSource");
        for(Object type:(Iterable<?>)Class.forName("net.minecraft.core.registries.BuiltInRegistries").getField("FLUID").get(null)){Object key=holder.invoke(type);if(!groups.containsKey(key))groups.put(key,flow.isInstance(type)?holder.invoke(source.invoke(type)):key);}
        var lookup=MethodHandles.lookup();Field interaction=actor.getDeclaredField("fluidInteraction");interaction.setAccessible(true);Method buoyancy=item.getDeclaredMethod("setUnderwaterMovement"),box=actor.getDeclaredMethod("getFluidInteractionBox");buoyancy.setAccessible(true);box.setAccessible(true);
        var owned=lookup.unreflect(org.bukkit.Bukkit.class.getMethod("isOwnedByCurrentRegion",org.bukkit.World.class,int.class,int.class)).asType(MethodType.methodType(boolean.class,Object.class,int.class,int.class));
        owned=MethodHandles.filterArguments(owned,0,lookup.unreflect(level.getMethod("getWorld")).asType(MethodType.methodType(Object.class,Object.class)));
        var bounds=new MethodHandle[6];int index=0;for(String name:List.of("minX","minY","minZ","maxX","maxY","maxZ"))bounds[index++]=lookup.unreflectGetter(area.getField(name)).asType(MethodType.methodType(double.class,Object.class));
        return new ItemBound(Collections.unmodifiableMap(groups),Set.copyOf(Arrays.asList(bound.tags)),lookup.unreflectGetter(interaction).asType(MethodType.methodType(Object.class,Object.class)),bound.trackers,bound.height,bound.fluidType,
            lookup.unreflect(buoyancy).asType(MethodType.methodType(void.class,Object.class)),lookup.unreflect(box).asType(MethodType.methodType(Object.class,Object.class)),lookup.unreflect(actor.getMethod("level")).asType(MethodType.methodType(Object.class,Object.class)),
            lookup.unreflectConstructor(mutable.getConstructor()).asType(MethodType.methodType(Object.class)),lookup.unreflect(mutable.getMethod("set",int.class,int.class,int.class)).asType(MethodType.methodType(void.class,Object.class,int.class,int.class,int.class)),
            lookup.unreflect(level.getMethod("getFluidState",position)).asType(MethodType.methodType(Object.class,Object.class,Object.class)),lookup.unreflect(state.getMethod("getHeight",Class.forName("net.minecraft.world.level.BlockGetter"),position)).asType(MethodType.methodType(double.class,Object.class,Object.class,Object.class)),
            lookup.unreflect(state.getMethod("typeHolder")).asType(MethodType.methodType(Object.class,Object.class)),lookup.unreflect(level.getMethod("hasChunk",int.class,int.class)).asType(MethodType.methodType(boolean.class,Object.class,int.class,int.class)),owned,bounds);
    }
    static void publish(Class<?> bridge,Record bound)throws ReflectiveOperationException{for(var component:bound.getClass().getRecordComponents())bridge.getField(component.getName()).set(null,component.getAccessor().invoke(bound));}
    static LivingBound resolveLiving(Bound bound,ItemBound items)throws ReflectiveOperationException{
        Class<?> actor=Class.forName(ENTITY),living=Class.forName(LIVING);var lookup=MethodHandles.lookup();
        return new LivingBound(bound.types,items.world,lookup.unreflect(actor.getMethod("getEyeY")).asType(MethodType.methodType(double.class,Object.class)),lookup.unreflect(actor.getMethod("getBlockX")).asType(MethodType.methodType(int.class,Object.class)),lookup.unreflect(actor.getMethod("getBlockZ")).asType(MethodType.methodType(int.class,Object.class)),
            lookup.unreflect(living.getMethod("isAlive")).asType(MethodType.methodType(boolean.class,Object.class)),bound.vehicle,lookup.unreflect(bound.boat.getMethod("isUnderWater")).asType(MethodType.methodType(boolean.class,Object.class)),lookup.unreflect(actor.getMethod("getBoundingBox")).asType(MethodType.methodType(Object.class,Object.class)),
            items.newPos,items.setPos,items.getFluid,items.fluidHeight,items.fluidHolder,items.loaded,items.owned,items.bounds,bound.boat);
    }
    static MotionBound resolveMotion(Bound bound,ItemBound items)throws ReflectiveOperationException{
        Class<?> actor=Class.forName(ENTITY),living=Class.forName(LIVING),state=Class.forName("net.minecraft.world.level.material.FluidState"),tag=Class.forName("net.minecraft.tags.TagKey"),vector=Class.forName("net.minecraft.world.phys.Vec3");Class.forName(FLOAT).getMethod("canUse");
        var lookup=MethodHandles.lookup();Method jump=living.getDeclaredMethod("jumpInLiquid",tag);jump.setAccessible(true);Field eyes=Class.forName(INTERACTION+"$Tracker").getDeclaredField("eyesInside");eyes.setAccessible(true);
        return new MotionBound(bound.types,items.interaction,bound.trackers,bound.height,bound.fluidType,items.fluidHolder,
            lookup.unreflect(living.getMethod("isAffectedByFluids")).asType(MethodType.methodType(boolean.class,Object.class)),lookup.unreflect(living.getMethod("canStandOnFluid",state)).asType(MethodType.methodType(boolean.class,Object.class,Object.class)),
            items.world,lookup.unreflect(actor.getMethod("blockPosition")).asType(MethodType.methodType(Object.class,Object.class)),lookup.unreflect(actor.getMethod("getBlockX")).asType(MethodType.methodType(int.class,Object.class)),lookup.unreflect(actor.getMethod("getBlockZ")).asType(MethodType.methodType(int.class,Object.class)),items.loaded,items.owned,items.getFluid,
            lookup.unreflect(actor.getMethod("getFluidJumpThreshold")).asType(MethodType.methodType(double.class,Object.class)),lookup.unreflect(actor.getMethod("addDeltaMovement",vector)).asType(MethodType.methodType(void.class,Object.class,Object.class)),lookup.unreflect(jump).asType(MethodType.methodType(void.class,Object.class,Object.class)),
            lookup.unreflectGetter(eyes).asType(MethodType.methodType(boolean.class,Object.class)),lookup.unreflect(living.getMethod("isSensitiveToWater")).asType(MethodType.methodType(boolean.class,Object.class)),living,
            vector.getConstructor(double.class,double.class,double.class).newInstance(0d,(double).04f,0d),Class.forName("net.minecraft.tags.FluidTags").getField("ENTITY_FLOATABLE").get(null));
    }
    static PathBound resolvePaths(ItemBound items)throws ReflectiveOperationException{
        Class<?> cache=Class.forName("net.minecraft.world.level.pathfinder.PathTypeCache"),actor=Class.forName(ENTITY),level=Class.forName("net.minecraft.world.level.Level");Class.forName(WALK);Class.forName(PATH_CONTEXT);
        Field entries=cache.getDeclaredField("pathTypes");entries.setAccessible(true);var lookup=MethodHandles.lookup();
        return new PathBound(lookup.unreflectGetter(entries).asType(MethodType.methodType(Object.class,Object.class)),items.world,lookup.unreflect(actor.getMethod("getBlockX")).asType(MethodType.methodType(int.class,Object.class)),lookup.unreflect(actor.getMethod("getBlockZ")).asType(MethodType.methodType(int.class,Object.class)),
            lookup.unreflect(Class.forName("net.minecraft.server.level.ServerLevel").getMethod("getPathTypeCache")).asType(MethodType.methodType(Object.class,Object.class)),lookup.unreflect(level.getMethod("getWorld")).asType(MethodType.methodType(Object.class,Object.class)));
    }
    private static Class<?> inject(String name,ClassLoader server,ClassLoader plugin)throws ReflectiveOperationException{
        try{return Class.forName(name,false,server);}catch(ClassNotFoundException absent){var locator=BridgeBytecode.locator(plugin);return new ByteBuddy().redefine(TypePool.Default.of(locator).describe(name).resolve(),locator).make().load(server,com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
    }
    public NativeOilEntityPhysics(ClassLoader pluginLoader,Map<String,NativeOilRegistry.Pair> pairs){
        try{
            bound=resolve(pairs);var items=resolveItems(bound);var living=resolveLiving(bound,items);var motion=resolveMotion(bound,items);paths=resolvePaths(items);Class<?> actor=Class.forName(ENTITY);
            bukkit=MethodHandles.publicLookup().unreflect(actor.getMethod("getBukkitEntity")).asType(MethodType.methodType(Object.class,Object.class));
            bridge=inject(BRIDGE,actor.getClassLoader(),pluginLoader);itemBridge=inject(ITEM_BRIDGE,actor.getClassLoader(),pluginLoader);livingBridge=inject(LIVING_BRIDGE,actor.getClassLoader(),pluginLoader);motionBridge=inject(MOTION_BRIDGE,actor.getClassLoader(),pluginLoader);pathBridge=inject(PATH_BRIDGE,actor.getClassLoader(),pluginLoader);
            installed=(AtomicBoolean)bridge.getField("installed").get(null);active=(AtomicBoolean)bridge.getField("active").get(null);failed=(AtomicBoolean)bridge.getField("failed").get(null);
            if(!installed.compareAndSet(false,true))throw new IllegalStateException("Native oil entity hooks are already installed");
            try{publish(bridge,bound);publish(itemBridge,items);publish(livingBridge,living);publish(motionBridge,motion);publish(pathBridge,paths);for(var helper:List.of(itemBridge,livingBridge,motionBridge,pathBridge)){helper.getField("active").set(null,active);helper.getField("failed").set(null,failed);}failed.set(false);active.set(false);}catch(ReflectiveOperationException error){installed.set(false);throw error;}
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind native oil entity physics",error);}
        Instrumentation agent;try{agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);}
        catch(RuntimeException|Error error){active.set(false);installed.set(false);throw error;}instrumentation=agent;
        transformer = installHooks(agent, bridge.getClassLoader(), installed);
    }

    static final Set<String> TARGETS = Set.of(ENTITY, INTERACTION, ITEM, LIVING, FLOAT, WALK, PATH_CONTEXT);

    // Other agents may retransform a class more than once. Only the server's copy counts.
    static final class HookCoverage extends AgentBuilder.Listener.Adapter {
        private final ClassLoader server;
        private final Set<String> missing = java.util.concurrent.ConcurrentHashMap.newKeySet();
        private final AtomicReference<Throwable> failure = new AtomicReference<>();

        HookCoverage(ClassLoader server) {
            this.server = server;
            missing.addAll(TARGETS);
        }

        @Override public void onError(String name, ClassLoader loader, JavaModule module, boolean loaded, Throwable error) {
            if (loader == server && TARGETS.contains(name))
                failure.compareAndSet(null, new IllegalStateException("Failed to transform " + name, error));
        }

        @Override public void onTransformation(TypeDescription type, ClassLoader loader, JavaModule module,
                                                boolean loaded, DynamicType dynamic) {
            if (loader == server) missing.remove(type.getName());
        }

        void verify() {
            if (failure.get() != null || !missing.isEmpty())
                throw new IllegalStateException("Native oil entity hooks were not installed; missing=" + missing, failure.get());
        }
    }

    private static ResettableClassFileTransformer installHooks(Instrumentation agent, ClassLoader server, AtomicBoolean installed) {
        ResettableClassFileTransformer hooks = null;
        try {
            var targets = new LinkedHashSet<Class<?>>();
            for (String name : TARGETS) {
                Class<?> type = Class.forName(name, false, server);
                if (type.getClassLoader() != server || !agent.isModifiableClass(type))
                    throw new IllegalStateException("Cannot transform native oil target " + name + " loaded by " + type.getClassLoader());
                targets.add(type);
            }
            var coverage = new HookCoverage(server);
            hooks = new AgentBuilder.Default().disableClassFormatChanges()
                    .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                    .with(new AgentBuilder.RedefinitionStrategy.DiscoveryStrategy.Explicit(targets))
                    .with(new AgentBuilder.RedefinitionStrategy.Listener.Adapter() {
                        @Override public Iterable<? extends List<Class<?>>> onError(int index, List<Class<?>> batch,
                                                                                  Throwable error, List<Class<?>> types) {
                            coverage.failure.compareAndSet(null, new IllegalStateException("JVM rejected oil hooks for " + batch, error));
                            return super.onError(index, batch, error, types);
                        }
                    })
                    .with(coverage)
                    .type(namedOneOf(TARGETS.toArray(String[]::new)), is(server))
                    .transform((builder,type,loader,module,domain) -> visitor(builder,type.getName()))
                    .installOn(agent);
            if (coverage.failure.get() == null && !coverage.missing.isEmpty()) {
                // Retry only missed classes, never reapply the complete batch.
                var missed = targets.stream().filter(type -> coverage.missing.contains(type.getName())).toArray(Class<?>[]::new);
                if (missed.length > 0) {
                    try {
                        agent.retransformClasses(missed);
                    } catch (java.lang.instrument.UnmodifiableClassException | RuntimeException | LinkageError error) {
                        coverage.failure.compareAndSet(null, error);
                    }
                }
            }
            coverage.verify();
            return hooks;
        } catch (ClassNotFoundException | RuntimeException | Error error) {
            try {
                if (hooks == null || hooks.reset(agent, AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))
                    installed.set(false);
                else error.addSuppressed(new IllegalStateException("Could not reset native oil hooks"));
            } catch (RuntimeException | Error cleanup) {
                error.addSuppressed(cleanup);
            }
            if (error instanceof Error fatal) throw fatal;
            if (error instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("Missing native oil target", error);
        }
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, String name) {
        if (name.equals(ITEM)) return NativeOilItemHook.visitor(builder);
        if (name.equals(LIVING)) return NativeOilMotionHook.visitor(NativeOilLivingHook.visitor(builder));
        if (name.equals(FLOAT))
            return builder.visit(Advice.to(NativeOilMotionHook.FloatGoal.class).on(named("canUse").and(takesArguments(0))));
        if (name.equals(WALK)) {
            if (CanvasOilPathHook.supports(builder.toTypeDescription())) return CanvasOilPathHook.visitor(builder, false);
            return NativeOilPathHook.visitor(builder);
        }
        if (name.equals(PATH_CONTEXT))
            return builder.visit(Advice.to(PathContextAdvice.class).on(isConstructor().and(takesArguments(2))));
        if (name.equals(INTERACTION))
            return builder.visit(Advice.to(AccumulatorAdvice.class).on(named("getCurrentAccumulatorFor").and(takesArguments(1))));
        return NativeOilMotionHook.entityVisitor(builder)
                .visit(Advice.to(UpdateAdvice.class).on(named("updateFluidInteraction").and(takesArguments(0))));
    }
    public static final class PathContextAdvice {
        @Advice.OnMethodExit public static void exit(@Advice.FieldValue("cache") Object cache,@Advice.Argument(1) Object actor){NativeOilPathBridge.context(cache,actor);}
    }
    public synchronized void bindPathStates(Collection<?> values){
        if(closed)throw new IllegalStateException("Oil physics is closed");var states=new IdentityHashMap<Object,Boolean>();
        try{Class<?> state=Class.forName("net.minecraft.world.level.block.state.BlockState"),fluid=Class.forName("net.minecraft.world.level.material.FluidState");Method getFluid=state.getMethod("getFluidState"),holder=fluid.getMethod("typeHolder");for(Object value:values)if(!state.isInstance(value)||!bound.types.containsKey(holder.invoke(getFluid.invoke(value)))||states.put(value,true)!=null)throw new IllegalArgumentException("Invalid or duplicate native oil path state");if(states.size()!=48)throw new IllegalArgumentException("All 48 oil path states are required");pathBridge.getField("states").set(null,Collections.unmodifiableMap(states));pathBridge.getMethod("invalidate").invoke(null);}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind oil path states",error);}
    }
    public static final class AccumulatorAdvice {
        @Advice.OnMethodExit public static void exit(@Advice.Argument(0) Object holder,@Advice.FieldValue("currentAccumulators") Map<Object,Object> values,@Advice.Return(readOnly=false,typing=Assigner.Typing.DYNAMIC) Object result){if(result==null)result=NativeOilEntityBridge.accumulator(holder,values);}
    }
    public static final class UpdateAdvice {
        @Advice.OnMethodExit public static void exit(@Advice.This Object actor,@Advice.FieldValue("fluidInteraction") Object interaction){NativeOilEntityBridge.after(actor,interaction);}
    }
    public synchronized void enabled(boolean value){active.set(value&&!closed&&!failed.get());}
    public boolean ready(){return active.get()&&!closed&&!failed.get();}
    static void clearPathCache(PathBound paths,Object level,Object cache,boolean stopping)throws Throwable{
        // Folia's shutdown thread owns the regions but has no current regionized world data.
        if(stopping||(Object)paths.cacheOf.invokeExact(level)==cache){Object[] entries=(Object[])(Object)paths.entries.invokeExact(cache);if(entries!=null)Arrays.fill(entries,null);}
    }
    @SuppressWarnings("unchecked") private void clearPaths()throws ReflectiveOperationException{
        pathBridge.getField("states").set(null,Map.of());
        var touched=(Map<Object,Object[]>)pathBridge.getMethod("drain").invoke(null);RuntimeException failure=null;
        for(var entry:touched.entrySet())try{
            Object cache=entry.getKey(),level=((WeakReference<?>)entry.getValue()[1]).get();if(level==null)continue;
            var world=(org.bukkit.World)(Object)paths.world.invokeExact(level);int x=(Integer)entry.getValue()[2],z=(Integer)entry.getValue()[3];
            Runnable clear=()->{try{if(org.bukkit.Bukkit.isOwnedByCurrentRegion(world,x,z)&&world.isChunkLoaded(x,z))clearPathCache(paths,level,cache,org.bukkit.Bukkit.isStopping());}catch(Throwable error){throw new IllegalStateException("Cannot clear native oil path cache",error);}};
            if(org.bukkit.Bukkit.isOwnedByCurrentRegion(world,x,z))clear.run();else{var engine=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(engine!=null&&engine.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(engine,world,x,z,clear);}catch(org.bukkit.plugin.IllegalPluginAccessException stopped){/* shortcut: unavailable owner or stopped CE cannot flush an old region cache; require a world reload after live CE shutdown. */}}
        }catch(Throwable error){if(failure==null)failure=new IllegalStateException("Cannot restore oil path caches",error);else failure.addSuppressed(error);}
        if(failure!=null)throw failure;
    }
    @SuppressWarnings("unchecked") @Override public synchronized void close(){
        if(closed)return;closed=true;active.set(false);RuntimeException failure=null;
        try{clearPaths();}catch(ReflectiveOperationException|RuntimeException error){failure=new IllegalStateException("Cannot clear native oil path physics",error);}
        try{bridge.getField("types").set(null,Map.of());bridge.getField("tags").set(null,new Object[0]);
            itemBridge.getField("groups").set(null,Map.of());itemBridge.getField("oils").set(null,Set.of());
            livingBridge.getField("types").set(null,Map.of());
            motionBridge.getField("types").set(null,Map.of());
            var touched=(Map<Object,WeakReference<Object>>)bridge.getMethod("drain").invoke(null);
            for(var entry:touched.entrySet())try{Object actor=entry.getValue().get();if(actor==null)continue;var entity=(org.bukkit.entity.Entity)(Object)bukkit.invokeExact(actor);Object interaction=entry.getKey();
                Runnable clear=()->{try{var map=(Map<?,?>)(Object)bound.currents.invokeExact(interaction);for(Object tag:bound.tags)map.remove(tag);}catch(Throwable error){throw new IllegalStateException("Cannot remove native oil entity accumulators",error);}};
                if(org.bukkit.Bukkit.isOwnedByCurrentRegion(entity))clear.run();else{var engine=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(engine!=null&&engine.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(engine,task->clear.run(),null);}catch(org.bukkit.plugin.IllegalPluginAccessException stopped){/* shortcut: stopped CE leaves inert native entries until entity disposal; add owner shutdown hooks if live CE unloading is required. */}}
            }catch(Throwable error){if(failure==null)failure=new IllegalStateException("Cannot clear native oil entity physics",error);else failure.addSuppressed(error);}
        }catch(Throwable error){if(failure==null)failure=new IllegalStateException("Cannot clear native oil entity physics",error);else failure.addSuppressed(error);}
        finally{if(transformer.reset(instrumentation,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))installed.set(false);else{var error=new IllegalStateException("Could not restore native oil entity methods");if(failure==null)failure=error;else failure.addSuppressed(error);}}
        if(failure!=null)throw failure;
    }
}
