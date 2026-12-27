package com.dirges.kaleidoscope.grilling.orchard;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import org.bukkit.*;
import org.bukkit.plugin.Plugin;

/** Plant neighbor reads run on their region owners; only the central plant may commit. */
public final class PlantNeighborhoods implements AutoCloseable {
    private static final int[][] ADJACENT={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    public record Cell(int index,int x,int y,int z){ }
    public record Value(int value,boolean matches){ }
    public record Sample(int[] values,boolean[] matches){ }
    private record Spot(UUID world,int x,int y,int z){ }
    private static final class Pending {
        final Object state;final boolean adjacent;final BooleanSupplier valid;final AtomicInteger attempts=new AtomicInteger(1);
        Pending(Object state,boolean adjacent,BooleanSupplier valid){this.state=state;this.adjacent=adjacent;this.valid=valid;}
    }
    private final Plugin plugin;
    private final ConcurrentMap<Spot,Pending> pending=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public PlantNeighborhoods(Plugin plugin){this.plugin=Objects.requireNonNull(plugin);}
    private boolean live(Spot spot,Pending token){return !closed&&plugin.isEnabled()&&pending.get(spot)==token&&token.valid.getAsBoolean();}
    public boolean pending(World world,int x,int y,int z){var spot=new Spot(world.getUID(),x,y,z);var token=pending.get(spot);return token!=null&&live(spot,token);}
    public void requestCrop(World world,int x,int y,int z,Object state,BooleanSupplier valid,Function<Cell,Value> read,BiConsumer<Sample,Integer> commit){
        request(world,x,y,z,state,valid,read,commit,null,false);
    }
    public void requestAdjacent(World world,int x,int y,int z,Object state,BooleanSupplier valid,Function<Cell,Value> read,BiConsumer<Sample,Integer> commit,Runnable unavailable){
        request(world,x,y,z,state,valid,read,commit,unavailable,true);
    }
    private void request(World world,int x,int y,int z,Object state,BooleanSupplier valid,Function<Cell,Value> read,BiConsumer<Sample,Integer> commit,Runnable unavailable,boolean adjacent){
        if(closed||!plugin.isEnabled()||!valid.getAsBoolean())return;
        if(!Bukkit.isOwnedByCurrentRegion(world,x>>4,z>>4))throw new IllegalStateException("Plant request requires its region owner");
        var spot=new Spot(world.getUID(),x,y,z);var token=new Pending(state,adjacent,valid);
        var previous=pending.putIfAbsent(spot,token);
        if(previous!=null){if(previous.state==state&&previous.adjacent==adjacent&&live(spot,previous)){previous.attempts.incrementAndGet();return;}if(!pending.replace(spot,previous,token))return;}
        if(closed){pending.remove(spot,token);return;}
        var cells=new ArrayList<Cell>();
        if(adjacent){for(int[] d:ADJACENT)cells.add(new Cell(cells.size(),x+d[0],y+d[1],z+d[2]));}
        else for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)cells.add(new Cell(cells.size(),x+dx,y,z+dz));
        var groups=new LinkedHashMap<Long,List<Cell>>();
        for(var cell:cells){long key=((long)(cell.x>>4)<<32)|((cell.z>>4)&0xffffffffL);groups.computeIfAbsent(key,ignored->new ArrayList<>()).add(cell);}
        for(long key:groups.keySet())if(!world.isChunkLoaded((int)(key>>32),(int)key)){deliver(world,spot,token,unavailable);return;}
        var sample=new Sample(new int[cells.size()],new boolean[cells.size()]);var work=new ArrayList<CompletableFuture<Void>>();
        for(var entry:groups.entrySet()){
            int cx=(int)(entry.getKey()>>32),cz=(int)(long)entry.getKey();var done=new CompletableFuture<Void>();work.add(done);
            Runnable task=()->{try{
                if(!live(spot,token)||!world.isChunkLoaded(cx,cz)||!Bukkit.isOwnedByCurrentRegion(world,cx,cz)){done.cancel(false);return;}
                for(var cell:entry.getValue()){var value=read.apply(cell);sample.values[cell.index]=value.value;sample.matches[cell.index]=value.matches;}
                if(live(spot,token))done.complete(null);else done.cancel(false);
            }catch(Throwable error){done.completeExceptionally(error);}};
            try{if(Bukkit.isOwnedByCurrentRegion(world,cx,cz))task.run();else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,cx,cz,task);}
            catch(RuntimeException error){done.completeExceptionally(error);}
        }
        CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).whenComplete((ignored,error)->{
            if(error!=null){if(error.getCause() instanceof CancellationException||error instanceof CancellationException)deliver(world,spot,token,unavailable);else{pending.remove(spot,token);if(!closed&&plugin.isEnabled())plugin.getLogger().log(java.util.logging.Level.WARNING,"Plant neighborhood read aborted",error);}return;}
            deliver(world,spot,token,()->commit.accept(sample,token.attempts.get()));
        });
    }
    private void deliver(World world,Spot spot,Pending token,Runnable action){
        if(action==null||!live(spot,token)){pending.remove(spot,token);return;}
        Runnable finish=()->{try{
            if(live(spot,token)&&world.isChunkLoaded(spot.x>>4,spot.z>>4)&&Bukkit.isOwnedByCurrentRegion(world,spot.x>>4,spot.z>>4)){pending.remove(spot,token);action.run();}
        }catch(RuntimeException|LinkageError failure){plugin.getLogger().log(java.util.logging.Level.SEVERE,"Plant neighborhood commit failed",failure);}finally{pending.remove(spot,token);}};
        try{if(Bukkit.isOwnedByCurrentRegion(world,spot.x>>4,spot.z>>4))finish.run();else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,spot.x>>4,spot.z>>4,finish);}
        catch(RuntimeException stopped){pending.remove(spot,token);if(!closed&&plugin.isEnabled())plugin.getLogger().log(java.util.logging.Level.WARNING,"Plant neighborhood owner dispatch aborted",stopped);}
    }
    @Override public void close(){closed=true;pending.clear();}
}
