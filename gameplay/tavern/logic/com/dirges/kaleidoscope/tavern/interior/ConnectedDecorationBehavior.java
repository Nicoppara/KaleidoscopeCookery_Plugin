package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.behavior.BlockBehavior;
import java.util.function.BooleanSupplier;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.CEWorld;
import com.dirges.kaleidoscope.runtime.block.ChunkReadiness;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;
import java.util.*;
import java.util.concurrent.*;

/** Source IConnectionBlock implementation shared by sofas and the counter, with separate neighbor families. */
public class ConnectedDecorationBehavior extends BukkitBlockBehavior implements FurnitureConnection {
    private record Spot(UUID world,BlockPos pos) { }
    private static final class Pending {
        final long generation,activation;final Direction facing;
        ChunkReadiness.Owner waiting;
        Pending(long generation,long activation,Direction facing){this.generation=generation;this.activation=activation;this.facing=facing;}
        synchronized void cancelWait(){if(waiting!=null){waiting.cancelAll();waiting=null;}}
        static boolean ready(CEWorld world,long[] chunks){for(long key:chunks){var chunk=world.getChunkAtIfLoaded(key);if(chunk==null||!chunk.isActivated())return false;}return true;}
    }
    private final AddonPlugin plugin;
    private final Class<? extends BlockBehavior> family;
    private final BooleanSupplier ready;
    private final ConcurrentMap<Spot,Pending> pending=new ConcurrentHashMap<>();
    protected ConnectedDecorationBehavior(BlockDefinition definition,AddonPlugin plugin,Class<? extends BlockBehavior> family,BooleanSupplier ready){
        super(definition);this.plugin=plugin;this.family=family;this.ready=ready;
        if(!new HashSet<>(definition.defaultState().<String>getProperty("connection").possibleValues()).equals(SofaRules.CONNECTIONS))throw new IllegalArgumentException("Connected decoration requires its six source connection states");
    }
    private SofaRules.Neighbor neighbor(World world,BlockPos pos){
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        if(state==null||state.behavior().getFirst(family)==null)return null;
        return new SofaRules.Neighbor(state.get(state.<Direction>getProperty("facing")),state.get(state.<String>getProperty("connection")));
    }
    private boolean active(){return plugin.isEnabled()&&ready.getAsBoolean()&&!CraftEngine.instance().isReloading();}
    private static boolean readable(World world,BlockPos pos){if(!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return false;var chunk=BukkitAdaptor.adapt(world).storageWorld().getChunkAtIfLoaded(pos);return chunk!=null&&chunk.isActivated();}
    List<BlockPos> neighbors(BlockPos pos,Direction facing){return List.of(pos.relative(facing.clockWise()),pos.relative(facing.counterClockWise()),pos.relative(facing));}
    ImmutableBlockState connect(ImmutableBlockState state,SofaRules.Neighbor[] values){
        return state.with(state.<String>getProperty("connection"),SofaRules.connection(state.get(state.<Direction>getProperty("facing")),values[0],values[1],values[2]));
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        if(state==null||!active())return null;
        var next=state.with(state.<Direction>getProperty("facing"),context.getHorizontalDirection().opposite());World world=(World)context.getLevel().platformWorld();
        var positions=neighbors(context.getClickedPos(),next.get(next.<Direction>getProperty("facing")));
        return allReadable(world, positions) ? connectLocal(world, next, positions) : next;
    }

    private static boolean allReadable(World world, List<BlockPos> positions) {
        for (int i = 0; i < positions.size(); i++) {
            if (!readable(world, positions.get(i))) return false;
        }
        return true;
    }

    private ImmutableBlockState connectLocal(World world, ImmutableBlockState state, List<BlockPos> positions) {
        var neighbors = new SofaRules.Neighbor[positions.size()];
        for (int i = 0; i < neighbors.length; i++) neighbors[i] = neighbor(world, positions.get(i));
        return connect(state, neighbors);
    }

    @Override public void onPlace(Object block,Object[] args){
        if(!active())return;
        var previous=BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);if(previous!=null&&previous.owner().value()==blockDefinition)return;
        var pos=LocationUtils.fromBlockPos(args[2]);World world=LevelProxy.INSTANCE.getWorld(args[1]);
        discard(new Spot(world.getUID(),pos));
        var placed=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if(placed==null||readable(world,pos)&&allReadable(world, neighbors(pos,placed.get(placed.<Direction>getProperty("facing")))))return;
        long generation=plugin.contentGeneration(),activation=plugin.activation();
        // Let CE finish publishing the placed block/entity before the boundary read can commit.
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,pos.x()>>4,pos.z()>>4,task->{
            if(!active()||plugin.contentGeneration()!=generation||plugin.activation()!=activation)return;
            if(!readable(world,pos)){refresh(world,pos,placed);return;}
            var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
            if(state!=null&&state.owner().value()==blockDefinition)refresh(world,pos,state);
        });
    }
    @Override public void affectNeighborsAfterRemoval(Object block,Object[] args){
        World world=LevelProxy.INSTANCE.getWorld(args[1]);discard(new Spot(world.getUID(),LocationUtils.fromBlockPos(args[2])));
        super.affectNeighborsAfterRemoval(block,args);
    }
    boolean needsUpdate(Direction facing,String connection,Direction side){
        return SofaRules.update(facing,connection,side);
    }
    @Override public Object updateShape(Object block,Object[] args){
        return update(args,args[0]);
    }
    Object update(Object[] args,Object wet){
        var state=BlockStateUtils.getOptionalCustomBlockState(wet).orElse(null);
        if(state==null||!active())return wet;
        World world=LevelProxy.INSTANCE.getWorld(args[updateShape$level]);var pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);
        var facing=state.get(state.<Direction>getProperty("facing"));var side=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if(!needsUpdate(facing,state.get(state.<String>getProperty("connection")),side))return wet;
        discard(new Spot(world.getUID(),pos));
        var positions=neighbors(pos,facing);
        if (readable(world,pos) && allReadable(world,positions))
            return connectLocal(world,state,positions).customBlockState().minecraftState();
        refresh(world,pos,state);return wet;
    }
    static long[] involvedChunks(BlockPos center, List<BlockPos> positions) {
        long[] keys = new long[positions.size() + 1];
        keys[0] = ChunkPos.asLong(center.x() >> 4, center.z() >> 4);
        int count = 1;
        next: for (var neighbor : positions) {
            long key = ChunkPos.asLong(neighbor.x() >> 4, neighbor.z() >> 4);
            for (int i = 0; i < count; i++) if (keys[i] == key) continue next;
            keys[count++] = key;
        }
        return count == keys.length ? keys : Arrays.copyOf(keys, count);
    }

    private void refresh(World world,BlockPos pos,ImmutableBlockState state){
        refresh(world,pos,state,state.get(state.<Direction>getProperty("facing")));
    }
    private void refresh(World world,BlockPos pos,ImmutableBlockState state,Direction facing){
        if(!active())return;
        var spot=new Spot(world.getUID(),pos);var token=new Pending(plugin.contentGeneration(),plugin.activation(),facing);var previous=pending.put(spot,token);if(previous!=null)previous.cancelWait();
        var positions=neighbors(pos,facing);var level=BukkitAdaptor.adapt(world).storageWorld();
        long[] chunks = involvedChunks(pos, positions);
        if(!Pending.ready(level,chunks)){
            java.util.concurrent.Executor dispatch=work->{if(active())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,pos.x()>>4,pos.z()>>4,task->work.run());}catch(RuntimeException stopped){discard(spot,token);}};
            synchronized(token){
                if(!live(spot,token))return;
                var owner=ChunkReadiness.owner(plugin,level,dispatch);token.waiting=owner;
                for(long chunk:chunks){if(!live(spot,token)){token.cancelWait();break;}owner.subscribeEachLoad(chunk,()->{
                    if(!live(spot,token)){discard(spot,token);return;}
                    if(!Pending.ready(level,chunks)||!readable(world,pos))return;
                    discard(spot,token);
                    if(state!=null&&CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()))!=state)return;
                    recheck(world,pos);
                });}
            }
            return;
        }
        if(state==null){discard(spot,token);recheck(world,pos);return;}
        var values=new SofaRules.Neighbor[positions.size()];var work=new ArrayList<CompletableFuture<Void>>();
        for(int i=0;i<positions.size();i++){
            int index=i;var target=positions.get(i);var done=new CompletableFuture<Void>();work.add(done);
            Runnable read=()->{try{if(!live(spot,token)||!readable(world,target)){done.cancel(false);return;}values[index]=neighbor(world,target);done.complete(null);}catch(Throwable failure){done.completeExceptionally(failure);}};
            try{if(readable(world,target))read.run();else if(world.isChunkLoaded(target.x()>>4,target.z()>>4))net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,target.x()>>4,target.z()>>4,read);else done.cancel(false);}
            catch(RuntimeException stopped){done.completeExceptionally(stopped);}
        }
        CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).whenComplete((ignored,failure)->{
            if(failure!=null||!live(spot,token)){
                boolean retry=live(spot,token)&&(failure instanceof CancellationException||failure!=null&&failure.getCause() instanceof CancellationException);
                discard(spot,token);
                if(retry)try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,pos.x()>>4,pos.z()>>4,task->{if(active()&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation&&!pending.containsKey(spot))refresh(world,pos,state,facing);});}catch(RuntimeException stopped){if(active())throw stopped;}
                if(failure!=null&&!(failure instanceof CancellationException)&&!(failure.getCause() instanceof CancellationException)&&active())plugin.getLogger().log(java.util.logging.Level.WARNING,"Decoration neighbor read aborted; current connection retained",failure);
                return;
            }
            Runnable commit=()->{try{
                if(!live(spot,token))return;
                if(!readable(world,pos)){refresh(world,pos,state,facing);return;}
                if(CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()))!=state)return;
                var next=connect(state,values);if(next!=state)CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),next,UpdateFlags.UPDATE_ALL,false);
            }finally{discard(spot,token);}};
            try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,pos.x()>>4,pos.z()>>4,task->commit.run());}catch(RuntimeException stopped){discard(spot,token);}
        });
    }
    private void recheck(World world,BlockPos pos){
        if(!active()||!readable(world,pos))return;
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        if(state!=null&&state.owner().value()==blockDefinition)refresh(world,pos,state);
    }
    private boolean live(Spot spot,Pending token){return active()&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation&&pending.get(spot)==token;}
    private void discard(Spot spot){var previous=pending.remove(spot);if(previous!=null)previous.cancelWait();}
    private boolean discard(Spot spot,Pending token){boolean removed=pending.remove(spot,token);token.cancelWait();return removed;}
    @Override public boolean currentDefinition(){return CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null)==blockDefinition;}
    @Override public void clearPending(boolean refresh){
        for(var entry:List.copyOf(pending.entrySet())){
            var spot=entry.getKey();var token=entry.getValue();if(!discard(spot,token))continue;
            if(refresh&&plugin.isEnabled()){
                World world=Bukkit.getWorld(spot.world);if(world==null)continue;
                try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,spot.pos.x()>>4,spot.pos.z()>>4,task->{
                    if(!active())return;
                    var definition=CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null);if(definition==null)return;
                    var behavior=definition.defaultState().behavior();var current=behavior.getFirst(ConnectedDecorationBehavior.class);
                    if(current==null){var sofa=behavior.getFirst(SofaBehavior.class);if(sofa!=null)current=sofa.connectionUpdates();}
                    if(current!=null)current.refresh(world,spot.pos,null,token.facing);
                });}catch(RuntimeException stopped){if(active())throw stopped;}
            }
        }
    }
}
