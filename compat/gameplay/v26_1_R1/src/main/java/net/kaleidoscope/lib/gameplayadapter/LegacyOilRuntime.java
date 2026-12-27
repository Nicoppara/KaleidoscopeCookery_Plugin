package net.kaleidoscope.lib.gameplayadapter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.material.*;
import org.bukkit.Bukkit;

/** Injected into the server loader. Private tags never enter the registry or vanilla water tags. */
public final class LegacyOilRuntime {
    private static volatile boolean enabled;
    private static volatile Map<Fluid,TagKey<Fluid>> oils=Map.of();
    private static volatile List<TagKey<Fluid>> oilTags=List.of();
    private static volatile Object[] cleanupTags=new Object[0];
    private static volatile Set<Object> pathStates=Set.of();
    private static volatile Object pathEpoch=new Object();
    private static final Map<Object,Object[]> pathCaches=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity,Object[]> touched=Collections.synchronizedMap(new WeakHashMap<>());
    private static final java.lang.reflect.Field INTERACTION,TRACKERS;private static final java.lang.reflect.Constructor<?> TRACKER;
    private static final java.lang.reflect.Method AFFECTED;
    private static final java.lang.reflect.Field PATH_CACHE,PATH_TYPES;
    static{try{INTERACTION=Entity.class.getDeclaredField("fluidInteraction");INTERACTION.setAccessible(true);TRACKERS=net.minecraft.world.entity.EntityFluidInteraction.class.getDeclaredField("trackerByFluid");TRACKERS.setAccessible(true);TRACKER=Class.forName("net.minecraft.world.entity.EntityFluidInteraction$Tracker").getDeclaredConstructor();TRACKER.setAccessible(true); AFFECTED=LivingEntity.class.getDeclaredMethod("isAffectedByFluids");AFFECTED.setAccessible(true);PATH_CACHE=net.minecraft.world.level.pathfinder.PathfindingContext.class.getDeclaredField("cache");PATH_CACHE.setAccessible(true);PATH_TYPES=net.minecraft.world.level.pathfinder.PathTypeCache.class.getDeclaredField("pathTypes");PATH_TYPES.setAccessible(true);}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    public static synchronized void configure(Map<String,Object[]> pairs){
        if(!oils.isEmpty())throw new IllegalStateException("Legacy oil runtime is already installed");
        var next=new IdentityHashMap<Fluid,TagKey<Fluid>>();String generation=UUID.randomUUID().toString();
        pairs.forEach((name,pair)->{var tag=TagKey.create(Registries.FLUID,net.minecraft.resources.Identifier.parse("kaleidoscope_grilling:physics/"+generation+"/"+name));next.put((Fluid)pair[0],tag);next.put((Fluid)pair[1],tag);});
        oilTags=List.copyOf(new HashSet<>(next.values()));cleanupTags=oilTags.toArray();
        oils=Collections.unmodifiableMap(next);
    }
    public static void enabled(boolean value){if(enabled!=value){enabled=value;pathEpoch=new Object();}}
    public static void paths(Collection<?> states){var copy=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());for(Object state:states)if(!(state instanceof net.minecraft.world.level.block.state.BlockState block)||!oils.containsKey(block.getFluidState().getType())||!copy.add(state))throw new IllegalArgumentException("Invalid oil path state");if(copy.size()!=48)throw new IllegalArgumentException("All 48 oil states are required");pathStates=Collections.unmodifiableSet(copy);pathEpoch=new Object();}
    public static boolean privateTag(boolean original,Object value,Object tag){if(!enabled)return original;var state=(FluidState)value;var expected=oils.get(state.getType());return expected!=null&&expected==tag||original;}
    private static boolean owned(Entity actor){
        if(!Bukkit.isOwnedByCurrentRegion(actor.getBukkitEntity()))return false;
        var box=actor.getBoundingBox();var world=actor.getBukkitEntity().getWorld();
        for(int x=((int)Math.floor(box.minX))>>4;x<=((int)Math.floor(box.maxX))>>4;x++)for(int z=((int)Math.floor(box.minZ))>>4;z<=((int)Math.floor(box.maxZ))>>4;z++)if(!Bukkit.isOwnedByCurrentRegion(world,x,z)||!actor.level().hasChunk(x,z))return false;
        return true;
    }
    public static void scan(Object value){
        if(!enabled)return;var actor=(Entity)value;if(!owned(actor))return;
        boolean wet=false;var tags=oilTags;
        try{var interaction=(net.minecraft.world.entity.EntityFluidInteraction)INTERACTION.get(actor);for(var tag:tags)if(actor.getFluidHeight(tag)>0){wet=true;interaction.applyCurrentTo(tag,actor,.014d);}}catch(IllegalAccessException error){throw new IllegalStateException(error);}
        if(wet&&!(actor.getVehicle()!=null&&actor.getVehicle().getBukkitEntity() instanceof org.bukkit.entity.Boat))actor.fallDistance*=.5;
        if(wet)touched.putIfAbsent(actor,cleanupTags);
    }
    private static double depth(Entity actor){if(!enabled)return 0;double result=0;for(var tag:oilTags)result=Math.max(result,actor.getFluidHeight(tag));return result;}
    private static boolean eye(Entity actor){
        if(!enabled||!owned(actor))return false;double y=actor.getEyeY();var vehicle=actor.getVehicle();
        if(vehicle!=null&&vehicle.getBukkitEntity() instanceof org.bukkit.entity.Boat&&!vehicle.isUnderWater()&&vehicle.getBoundingBox().minY<=y&&vehicle.getBoundingBox().maxY>=y)return false;
        var pos=BlockPos.containing(actor.getX(),y,actor.getZ());var state=actor.level().getFluidState(pos);return oils.containsKey(state.getType())&&pos.getY()+state.getHeight(actor.level(),pos)>y;
    }
    public static boolean water(Object value){var actor=(Entity)value;return actor.isInWater()||depth(actor)>0;}
    public static boolean underwater(Object value){var actor=(Entity)value;return actor.isUnderWater()||eye(actor);}
    public static double height(Object value,Object tag){var actor=(Entity)value;double original=actor.getFluidHeight((TagKey<Fluid>)tag);return tag==FluidTags.WATER?Math.max(original,depth(actor)):original;}
    public static boolean eyeIn(Object value,Object tag){var actor=(Entity)value;return actor.isEyeInFluid((TagKey<Fluid>)tag)||tag==FluidTags.WATER&&eye(actor);}
    public static boolean tagged(Object value,Object tag){var state=(FluidState)value;return state.is((TagKey<Fluid>)tag)||enabled&&tag==FluidTags.WATER&&oils.containsKey(state.getType());}
    public static boolean breathe(Object value){var actor=(LivingEntity)value;return actor.canBreatheUnderwater()&&!eye(actor);}
    public static boolean refill(boolean original,Object value){return original&&!eye((Entity)value);}
    public static boolean dismount(boolean original,Object value){return original&&!eye((Entity)value);}
    public static boolean travel(boolean original,Object value,Object fluid){var actor=(LivingEntity)value;try{return original||enabled&&oils.containsKey(((FluidState)fluid).getType())&&depth(actor)>0&&(boolean)AFFECTED.invoke(actor)&&!actor.canStandOnFluid((FluidState)fluid);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    public static boolean path(boolean original,Object state){return original||enabled&&pathStates.contains(state);}
    public static boolean pathfindable(Object value,Object type){var state=(net.minecraft.world.level.block.state.BlockState)value;return state.isPathfindable((net.minecraft.world.level.pathfinder.PathComputationType)type)||enabled&&(type==net.minecraft.world.level.pathfinder.PathComputationType.LAND||type==net.minecraft.world.level.pathfinder.PathComputationType.WATER)&&pathStates.contains(state);}
    public static void context(Object value,Object actor){
        if(oils.isEmpty())return;
        try{Object cache=PATH_CACHE.get(value);if(cache==null)return;Object epoch=pathEpoch;
            synchronized(pathCaches){var prior=pathCaches.get(cache);if(prior==null||prior[0]!=epoch){clearCache(cache);pathCaches.put(cache,new Object[]{epoch,new java.lang.ref.WeakReference<>((Entity)actor)});}}
        }catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    public static Map<org.bukkit.entity.Entity,Object> drainCaches(){var result=new IdentityHashMap<org.bukkit.entity.Entity,Object>();synchronized(pathCaches){pathCaches.forEach((cache,entry)->{var entity=(Entity)((java.lang.ref.WeakReference<?>)entry[1]).get();if(entity!=null)result.put(entity.getBukkitEntity(),cache);});pathCaches.clear();}return result;}
    public static void clearCache(Object cache){
        // Paper forks may allocate this storage lazily, or release it when clearing the cache.
        try{Object[] entries=(Object[])PATH_TYPES.get(cache);if(entries!=null)Arrays.fill(entries,null);}
        catch(IllegalAccessException error){throw new IllegalStateException(error);}
    }
    public static Map<org.bukkit.entity.Entity,Object[]> drain(){
        enabled=false;var result=new IdentityHashMap<org.bukkit.entity.Entity,Object[]>();synchronized(touched){touched.forEach((entity,tags)->result.put(entity.getBukkitEntity(),tags));touched.clear();}oils=Map.of();oilTags=List.of();cleanupTags=new Object[0];pathStates=Set.of();return result;
    }
    public static void clear(org.bukkit.entity.Entity entity,Object[] tags){try{var nativeEntity=((org.bukkit.craftbukkit.entity.CraftEntity)entity).getHandle();var trackers=(Map<?,?>)TRACKERS.get(INTERACTION.get(nativeEntity));for(Object tag:tags)trackers.remove(tag);}catch(IllegalAccessException error){throw new IllegalStateException(error);}}
    public static Object tracker(Object original,Object fluid,Object interaction){if(!enabled)return original;var tag=oils.get(fluid);if(tag==null)return original;try{var map=(Map<Object,Object>)TRACKERS.get(interaction);Object value=map.get(tag);if(value==null){value=TRACKER.newInstance();map.put(tag,value);}return value;}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
}
