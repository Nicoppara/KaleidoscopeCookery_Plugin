package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.CEWorld;
import com.dirges.kaleidoscope.runtime.block.ChunkReadiness;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;
import java.util.*;
import java.util.concurrent.*;

/** Original table pairing; a pending placement resolves its chosen axis before later neighbor axes. */
public final class TableBehavior extends WaterloggedBlockBehavior implements FurnitureConnection {
    private record Spot(UUID world,BlockPos pos) { }
    private static final class Pending {
        final ImmutableBlockState before;final long generation,activation;final Direction.Axis first;
        final Set<Direction.Axis> later=new LinkedHashSet<>();
        ChunkReadiness.Owner waiting;
        Pending(ImmutableBlockState before,long generation,long activation,Direction.Axis first){this.before=before;this.generation=generation;this.activation=activation;this.first=first;}
        synchronized void cancelWait(){if(waiting!=null){waiting.cancelAll();waiting=null;}}
        static boolean ready(CEWorld world,long[] chunks){for(long key:chunks){var chunk=world.getChunkAtIfLoaded(key);if(chunk==null||!chunk.isActivated())return false;}return true;}
    }
    private final AddonPlugin plugin;
    private final Property<Direction.Axis> axis;
    private final Property<Integer> position;
    private final Map<Spot,Pending> pending=new ConcurrentHashMap<>();
    public TableBehavior(BlockDefinition definition,AddonPlugin plugin){
        super(definition,definition.defaultState().getProperty("waterlogged"));this.plugin=plugin;
        axis=definition.defaultState().getProperty("axis");position=definition.defaultState().getProperty("position");
        if(!axis.possibleValues().containsAll(Set.of(Direction.Axis.X, Direction.Axis.Z))||!new HashSet<>(position.possibleValues()).equals(Set.of(0,1,2,3)))throw new IllegalArgumentException("Table requires two horizontal axes and four source row positions");
    }
    private boolean active(){return plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    private static boolean readable(World world,BlockPos pos){if(!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return false;var chunk=BukkitAdaptor.adapt(world).storageWorld().getChunkAtIfLoaded(pos);return chunk!=null&&chunk.isActivated();}
    record Ends(BlockPos positive, BlockPos negative) {
        static Ends of(BlockPos center, Direction.Axis axis) {
            return axis == Direction.Axis.X
                    ? new Ends(center.relative(Direction.EAST), center.relative(Direction.WEST))
                    : new Ends(center.relative(Direction.SOUTH), center.relative(Direction.NORTH));
        }

        long[] chunks(BlockPos center) {
            long home = chunk(center);
            // A two-block span can cross only one horizontal chunk boundary.
            long other = chunk(positive);
            if (other == home) other = chunk(negative);
            return home == other ? new long[]{home} : new long[]{home, other};
        }

        private static long chunk(BlockPos pos) {
            return ChunkPos.asLong(pos.x() >> 4, pos.z() >> 4);
        }
    }

    private TableConnections.State value(ImmutableBlockState state){return TableConnections.state(state.get(axis),state.get(position));}
    private TableConnections.State neighbor(World world,BlockPos pos){
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        return state!=null&&state.owner().value()==blockDefinition?value(state):null;
    }
    private ImmutableBlockState resolve(World world, BlockPos pos, ImmutableBlockState base, Direction.Axis axis) {
        if (!TableConnections.canCheck(value(base), axis)) return base;
        Ends ends = Ends.of(pos, axis);
        if (!readable(world, ends.positive) || !readable(world, ends.negative)) {
            request(world, pos, base, axis);
            return base;
        }
        return join(base, axis, neighbor(world, ends.positive), neighbor(world, ends.negative));
    }

    private ImmutableBlockState join(ImmutableBlockState base, Direction.Axis direction,
                                     TableConnections.State positive, TableConnections.State negative) {
        var current = value(base);
        var next = TableConnections.update(current, direction, positive, negative);
        if (current.equals(next)) return base;
        return base.with(axis, next.axis()).with(position, next.position());
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var base = super.updateStateForPlacement(context, state);
        if (!active() || base == null) return null;
        var direction = context.getClickedFace().axis();
        if (direction == Direction.Axis.Y) {
            direction = context.getHorizontalDirection().axis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        }
        return resolve((World) context.getLevel().platformWorld(), context.getClickedPos(), base.with(axis, direction), direction);
    }

    @Override public Object updateShape(Object block,Object[] args){
        Object original=super.updateShape(block,args);var state=BlockStateUtils.getOptionalCustomBlockState(original).orElse(null);
        if(state==null||!active())return original;
        var check=DirectionUtils.fromNMSDirection(args[updateShape$direction]).axis();if(check==Direction.Axis.Y)return original;
        World world=LevelProxy.INSTANCE.getWorld(args[updateShape$level]);var pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);
        if(!readable(world,pos)){
            if(world.isChunkLoaded(pos.x()>>4,pos.z()>>4))try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,pos.x()>>4,pos.z()>>4,task->{if(readable(world,pos))recheck(world,pos,check);else request(world,pos,state,check);});}catch(RuntimeException stopped){if(active())throw stopped;}
            return original;
        }
        var spot=new Spot(world.getUID(),pos);var before=pending.get(spot);
        if(before!=null&&live(spot,before)&&before.before==state){before.later.add(check);return original;}
        discard(spot);
        var result = resolve(world, pos, state, check);
        return result == state ? original : result.customBlockState().minecraftState();
    }

    private CompletableFuture<TableConnections.State> readEnd(World world, Spot spot, Pending token, BlockPos target) {
        var result = new CompletableFuture<TableConnections.State>();
        Runnable query = () -> {
            try {
                if (live(spot, token) && readable(world, target)) result.complete(neighbor(world, target));
                else result.cancel(false);
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        };
        try {
            int cx = target.x() >> 4, cz = target.z() >> 4;
            if (!world.isChunkLoaded(cx, cz)) result.cancel(false);
            else if (Bukkit.isOwnedByCurrentRegion(world, cx, cz)) query.run();
            else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, world, cx, cz, query);
        } catch (RuntimeException stopped) {
            result.completeExceptionally(stopped);
        }
        return result;
    }

    private void request(World world,BlockPos pos,ImmutableBlockState state,Direction.Axis check){
        if(!active())return;
        var spot=new Spot(world.getUID(),pos);var token=new Pending(state,plugin.contentGeneration(),plugin.activation(),check);var previous=pending.put(spot,token);if(previous!=null)previous.cancelWait();
        var ends = Ends.of(pos, check);
        var level = BukkitAdaptor.adapt(world).storageWorld();
        long[] chunks = ends.chunks(pos);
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
                    recheck(world,pos,check);for(var later:token.later)recheck(world,pos,later);
                });}
            }
            return;
        }
        if(state==null){discard(spot,token);recheck(world,pos,check);return;}
        // The futures exchange immutable neighbor data only. All block writes and
        // retries return to the center region, including cancellation on unload.
        var positive = readEnd(world, spot, token, ends.positive);
        var negative = readEnd(world, spot, token, ends.negative);
        CompletableFuture.allOf(positive, negative).whenComplete((ignored, failure) -> {
            if (!live(spot, token)) {
                discard(spot, token);
                return;
            }
            try {
                net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin, world, pos.x() >> 4, pos.z() >> 4, task -> {
                    if (!live(spot, token) || !discard(spot, token)) return;
                    if (failure != null && !(failure instanceof CancellationException)
                            && !(failure.getCause() instanceof CancellationException)) {
                        plugin.getLogger().log(java.util.logging.Level.WARNING, "Table neighbor read aborted; current row retained", failure);
                        return;
                    }
                    if (failure != null || !readable(world, pos)) {
                        request(world, pos, state, check);
                        var retry = pending.get(spot);
                        if (retry != null) retry.later.addAll(token.later);
                        return;
                    }
                    if (CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(), pos.y(), pos.z())) != state) return;
                    placeIfChanged(world, pos, state, join(state, check, positive.join(), negative.join()));
                    for (var deferred : token.later) recheck(world, pos, deferred);
                });
            } catch (RuntimeException stopped) {
                discard(spot, token);
            }
        });
    }

    private void placeIfChanged(World world, BlockPos pos, ImmutableBlockState before, ImmutableBlockState after) {
        if (before == after) return;
        var location = new Location(world, pos.x(), pos.y(), pos.z());
        CraftEngineBlocks.place(location, after, UpdateFlags.UPDATE_ALL, false);
    }

    private void recheck(World world,BlockPos pos,Direction.Axis check){
        if(!active()||!readable(world,pos))return;var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        if(state==null||state.owner().value()!=blockDefinition)return;
        var spot=new Spot(world.getUID(),pos);var before=pending.get(spot);if(before!=null&&live(spot,before)){before.later.add(check);return;}
        placeIfChanged(world, pos, state, resolve(world, pos, state, check));
    }

    private boolean live(Spot spot,Pending token){return active()&&pending.get(spot)==token&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation;}
    private void discard(Spot spot){var previous=pending.remove(spot);if(previous!=null)previous.cancelWait();}
    private boolean discard(Spot spot,Pending token){boolean removed=pending.remove(spot,token);token.cancelWait();return removed;}
    public boolean currentDefinition(){return CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null)==blockDefinition;}
    public void clearPending(boolean refresh){
        for(var entry:List.copyOf(pending.entrySet())){
            var spot=entry.getKey();var token=entry.getValue();if(!discard(spot,token))continue;
            if(refresh&&plugin.isEnabled()){
                World world=Bukkit.getWorld(spot.world);if(world==null)continue;
                try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,spot.pos.x()>>4,spot.pos.z()>>4,task->{
                    if(!active())return;
                    var definition=CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null);
                    var current=definition==null?null:definition.defaultState().behavior().getFirst(TableBehavior.class);
                    if(current!=null){
                        current.request(world,spot.pos,null,token.first);
                        var next=current.pending.get(spot);
                        if(next!=null)next.later.addAll(token.later);else for(var later:token.later)current.recheck(world,spot.pos,later);
                    }
                });}catch(RuntimeException stopped){if(active())throw stopped;}
            }
        }
    }
    @Override public void affectNeighborsAfterRemoval(Object block,Object[] args){World world=LevelProxy.INSTANCE.getWorld(args[1]);discard(new Spot(world.getUID(),LocationUtils.fromBlockPos(args[2])));super.affectNeighborsAfterRemoval(block,args);}
    @Override public boolean isPathFindable(Object block,Object[] args){return false;}
}
