package com.dirges.kaleidoscope.runtime.effect;

import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.EntityGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Typed native queries on owned areas, with owner-dispatched delivery for Folia boundaries. */
public final class EffectEntities {
    public static <T extends Entity> List<T> nearbyOwned(Entity source, BoundingBox bounds, Class<T> type) {
        return source.getWorld().getNearbyEntities(bounds, entity -> type.isInstance(entity) && Bukkit.isOwnedByCurrentRegion(entity)).stream().map(type::cast).toList();
    }
    public record Chunk(int x,int z){ }
    private EffectEntities(){ }
    public static List<Chunk> chunks(BoundingBox box){
        for(double value:new double[]{box.getMinX(),box.getMinY(),box.getMinZ(),box.getMaxX(),box.getMaxY(),box.getMaxZ()})if(!Double.isFinite(value))throw new IllegalArgumentException("Invalid effect query bounds");
        int minX=section(box.getMinX()-2),maxX=section(box.getMaxX()+2),minZ=section(box.getMinZ()-2),maxZ=section(box.getMaxZ()+2);
        long width=(long)maxX-minX+1,depth=(long)maxZ-minZ+1,layers=(long)section(box.getMaxY()+2)-section(box.getMinY()-2)+1;
        // Include legal scaled dragons/slimes; reject corrupt dimensions before allocating work.
        if(width<=0||depth<=0||layers<=0||width>16384||depth>16384||layers>16384||width*depth>16384||width*depth*layers>1_048_576)throw new IllegalArgumentException("Oversized effect query bounds");
        var result=new ArrayList<Chunk>((int)(width*depth));for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)result.add(new Chunk(x,z));return List.copyOf(result);
    }
    private static int section(double coordinate){double value=Math.floor(coordinate/16);if(value<Integer.MIN_VALUE||value>=Integer.MAX_VALUE)throw new IllegalArgumentException("Effect outside section coordinates");return (int)value;}
    public static <T extends Entity> CompletableFuture<Void> visit(Plugin plugin,LivingEntity caster,BoundingBox box,Class<?> nativeType,Class<T> type,BooleanSupplier active,Consumer<T> action){
        return visitAsync(plugin,caster,box,nativeType,type,active,entity->{action.accept(entity);return CompletableFuture.completedFuture(null);});
    }
    public static <T extends Entity> CompletableFuture<Void> visitAsync(Plugin plugin,LivingEntity caster,BoundingBox box,Class<?> nativeType,Class<T> type,BooleanSupplier active,Function<T,CompletableFuture<Void>> action){
        if(!Bukkit.isOwnedByCurrentRegion(caster))return CompletableFuture.failedFuture(new IllegalStateException("Effect query requires the caster owner"));
        return visitAsync(plugin,caster.getWorld(),EntityProxy.INSTANCE.getLevel(CraftEntityProxy.INSTANCE.getEntity(caster)),box,nativeType,type,active,action);
    }
    public static <T extends Entity> CompletableFuture<Void> visit(Plugin plugin,Location origin,BoundingBox box,Class<?> nativeType,Class<T> type,BooleanSupplier active,Consumer<T> action){
        if(!Bukkit.isOwnedByCurrentRegion(origin))return CompletableFuture.failedFuture(new IllegalStateException("Block effect query requires the source owner"));
        World world=Objects.requireNonNull(origin.getWorld());
        return visitAsync(plugin,world,CraftWorldProxy.INSTANCE.getWorld(world),box,nativeType,type,active,entity->{action.accept(entity);return CompletableFuture.completedFuture(null);});
    }
    private static <T extends Entity> CompletableFuture<Void> visitAsync(Plugin plugin,World world,Object level,BoundingBox box,Class<?> nativeType,Class<T> type,BooleanSupplier active,Function<T,CompletableFuture<Void>> action){
        var area=box.clone();var chunks=chunks(area);boolean local=true;
        for(var chunk:chunks)if(!world.isChunkLoaded(chunk.x,chunk.z)||!Bukkit.isOwnedByCurrentRegion(world,chunk.x,chunk.z)){local=false;break;}
        if(local){try{
            if(!active.getAsBoolean())return CompletableFuture.completedFuture(null);
            var work=new ArrayList<CompletableFuture<Void>>();
            for(Object value:query(level,nativeType,area)){
                Entity entity=EntityProxy.INSTANCE.getBukkitEntity(value);if(type.isInstance(entity))work.add(deliver(plugin,world,area,type.cast(entity),active,action));
            }
            return all(work);
        }catch(RuntimeException|LinkageError error){return CompletableFuture.failedFuture(error);}}
        var seen=ConcurrentHashMap.<UUID>newKeySet();var pending=new ArrayList<CompletableFuture<Void>>();
        for(var chunk:chunks){if(!world.isChunkLoaded(chunk.x,chunk.z))continue;var done=new CompletableFuture<Void>();pending.add(done);
            Runnable visit=()->{try{
                if(!active.getAsBoolean()||!world.isChunkLoaded(chunk.x,chunk.z)){done.complete(null);return;}
                var part=part(area,chunk);if(part==null){done.complete(null);return;}
                var work=new ArrayList<CompletableFuture<Void>>();for(Object value:query(level,nativeType,part)){Entity entity=EntityProxy.INSTANCE.getBukkitEntity(value);if(type.isInstance(entity)&&seen.add(entity.getUniqueId()))work.add(deliver(plugin,world,area,type.cast(entity),active,action));}
                all(work).whenComplete((ignored,error)->{if(error==null)done.complete(null);else done.completeExceptionally(error);});
            }catch(RuntimeException|LinkageError error){done.completeExceptionally(error);}};
            try{if(Bukkit.isOwnedByCurrentRegion(world,chunk.x,chunk.z))visit.run();else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,chunk.x,chunk.z,visit);}catch(RuntimeException error){done.completeExceptionally(error);}
        }
        return all(pending);
    }
    private static BoundingBox part(BoundingBox area,Chunk chunk){double minX=Math.max(area.getMinX(),chunk.x*16d),maxX=Math.min(area.getMaxX(),chunk.x*16d+16),minZ=Math.max(area.getMinZ(),chunk.z*16d),maxZ=Math.min(area.getMaxZ(),chunk.z*16d+16);return minX<maxX&&minZ<maxZ?new BoundingBox(minX,area.getMinY(),minZ,maxX,area.getMaxY(),maxZ):null;}
    private static Iterable<?> query(Object level,Class<?> type,BoundingBox area){return EntityGetterProxy.INSTANCE.getEntitiesOfClass(level,type,AABBProxy.INSTANCE.newInstance(area.getMinX(),area.getMinY(),area.getMinZ(),area.getMaxX(),area.getMaxY(),area.getMaxZ()),entity->true);}
    private static <T extends Entity> CompletableFuture<Void> deliver(Plugin plugin,World world,BoundingBox area,T entity,BooleanSupplier active,Function<T,CompletableFuture<Void>> action){
        Supplier<CompletableFuture<Void>> run=()->active.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(entity)&&entity.isValid()&&entity.getWorld()==world&&area.overlaps(entity.getBoundingBox())?Objects.requireNonNull(action.apply(entity)):CompletableFuture.completedFuture(null);
        if(Bukkit.isOwnedByCurrentRegion(entity)){try{return run.get();}catch(RuntimeException|LinkageError error){return CompletableFuture.failedFuture(error);}}
        var done=new CompletableFuture<Void>();try{var task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(plugin,ignored->{try{run.get().whenComplete((value,error)->{if(error==null)done.complete(null);else done.completeExceptionally(error);});}catch(RuntimeException|LinkageError error){done.completeExceptionally(error);}},()->done.complete(null));if(task==null)done.complete(null);}catch(RuntimeException error){done.completeExceptionally(error);}return done;
    }
    private static CompletableFuture<Void> all(List<CompletableFuture<Void>> work){return CompletableFuture.allOf(work.toArray(CompletableFuture[]::new));}
}
