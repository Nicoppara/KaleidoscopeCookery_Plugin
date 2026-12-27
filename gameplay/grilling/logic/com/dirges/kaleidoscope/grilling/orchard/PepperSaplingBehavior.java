package com.dirges.kaleidoscope.grilling.orchard;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.*;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.*;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.world.StructureGrowEvent;
import java.util.*;
import java.util.concurrent.CancellationException;

public final class PepperSaplingBehavior extends BukkitBlockBehavior implements RandomTickBlock,BonemealableBlock {
    private static final Key LOG=Key.of("kaleidoscope_grilling:pepper_log"),LEAVES=Key.of("kaleidoscope_grilling:pepper_leaves");
    private static final Object DIRT=net.momirealms.craftengine.bukkit.util.BlockTags.getOrCreate(Key.of(PepperTreePlan.SOIL_TAG));
    private final Property<Integer> stage;
    private final KaleidoscopeGrillingPlugin plugin;
    public PepperSaplingBehavior(BlockDefinition block,ConfigSection section,KaleidoscopeGrillingPlugin plugin) {
        super(block);stage=BlockBehaviorFactory.getProperty(section.path(),block,"stage",Integer.class);
        this.plugin=plugin;
        if(!(stage instanceof net.momirealms.craftengine.core.block.property.IntegerProperty range)||range.min!=0||range.max!=1)throw new IllegalArgumentException("Pepper sapling requires stage 0..1");
    }
    private boolean ready(){return plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    @Override public boolean canRandomlyTick(ImmutableBlockState state) {return ready();}
    @Override public void randomTick(Object block,Object[] args) {
        if(!ready())return;
        if(CropBlockBehavior.getRawBrightness(args[1],LocationUtils.above(args[2]))>=9 && PepperNative.nextInt(args[3],7)==0)
            advance(args[1],args[2],args[0],args[3],false);
    }
    @Override public boolean isValidBonemealTarget(Object block,Object[] args) {return ready();}
    @Override public boolean isBonemealSuccess(Object block,Object[] args) {return ready()&&PepperNative.nextFloat(LevelProxy.INSTANCE.getRandom(args[0]))<.45f;}
    @Override public void performBonemeal(Object block,Object[] args) {advance(args[0],args[2],args[3],args[1],true);}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!ready())return InteractionResult.FAIL;
        var player=context.getPlayer();var item=context.getItem();
        if(player==null || player.isAdventureMode() || item==null || item.isEmpty() || !item.vanillaId().asString().equals("minecraft:bone_meal"))return InteractionResult.PASS;
        var pos=context.getClickedPos();var location=new Location((World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z());
        if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test((org.bukkit.entity.Player)player.platformPlayer(),net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location))return InteractionResult.SUCCESS_AND_CANCEL;
        return InteractionResult.SUCCESS;
    }
    private void advance(Object level,Object nativePos,Object original,Object random,boolean bonemeal) {
        if(!ready())return;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        java.util.function.BooleanSupplier valid=()->ready()&&plugin.activation()==activation&&plugin.contentGeneration()==generation;
        var before=BlockStateUtils.getOptionalCustomBlockState(original).orElse(null);if(before==null) return;
        var origin=LocationUtils.fromBlockPos(nativePos);World world=LevelProxy.INSTANCE.getWorld(level);
        if(!owned(world,origin.x(),origin.y(),origin.z())) return;
        if(BlockStateUtils.blockDataToBlockState(world.getBlockAt(origin.x(),origin.y(),origin.z()).getBlockData())!=original)return;
        if(before.get(stage)==0) {
            var block=world.getBlockAt(origin.x(),origin.y(),origin.z());var next=block.getState();next.setBlockData(BlockStateUtils.fromBlockData(before.with(stage,1).customBlockState().minecraftState()));
            var event=new org.bukkit.event.block.BlockGrowEvent(block,next);
            if(event.callEvent()&&valid.getAsBoolean()&&owned(world,origin.x(),origin.y(),origin.z())&&BlockStateUtils.blockDataToBlockState(block.getBlockData())==original){
                if(NativeTreeCapture.active(level)){var guard=plugin.treeCaptures();if(guard==null||!guard.watch(block.getLocation(),()->valid.getAsBoolean()&&owned(world,origin.x(),origin.y(),origin.z())&&BlockStateUtils.blockDataToBlockState(block.getBlockData())==original))return;}
                LevelWriterProxy.INSTANCE.setBlock(level,nativePos,BlockStateUtils.blockDataToBlockState(event.getNewState().getBlockData()),UpdateFlags.UPDATE_NONE);
            }
            return;
        }
        var log=CraftEngineBlocks.byId(LOG);
        var leaves=CraftEngineBlocks.byId(LEAVES);if(log==null || leaves==null) return;
        // An unavailable footprint keeps the sapling for a later native growth attempt; never force-load a neighbor.
        for(int x=(origin.x()-1)>>4;x<=((origin.x()+1)>>4);x++)for(int z=(origin.z()-1)>>4;z<=((origin.z()+1)>>4);z++)
            if(!world.isChunkLoaded(x,z)||!Bukkit.isOwnedByCurrentRegion(world,x,z))return;
        if(origin.y()<world.getMinHeight()+1 || origin.y()>=world.getMaxHeight()) return;
        var reads=new LinkedHashMap<org.bukkit.block.Block,BlockData>();
        java.util.function.Function<PepperTreePlan.Pos,org.bukkit.block.Block> target=pos->world.getBlockAt(origin.x()+pos.x(),origin.y()+pos.y(),origin.z()+pos.z());
        java.util.function.Function<PepperTreePlan.Pos,BlockData> read=pos->reads.computeIfAbsent(target.apply(pos),block->block.getBlockData().clone());
        var ground=target.apply(new PepperTreePlan.Pos(0,-1,0));reads.put(ground,ground.getBlockData().clone());
        var plan=PepperTreePlan.create(bound->PepperNative.nextInt(random,bound),()->PepperNative.nextFloat(random),
                y->{if(y==0)return true;if(origin.y()+y>=world.getMaxHeight())return false;Object nativeState=BlockStateUtils.blockDataToBlockState(read.apply(new PepperTreePlan.Pos(0,y,0)));return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(nativeState)||BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isReplaceable(nativeState);},
                pos->BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(BlockStateUtils.blockDataToBlockState(read.apply(pos))),
                BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(BlockStateUtils.blockDataToBlockState(reads.get(ground)),DIRT));
        if(plan.isEmpty()) return;
        for(var cell:plan)reads.computeIfAbsent(target.apply(cell.pos()),block->block.getBlockData().clone());
        if(NativeTreeCapture.active(level)){
            var guard=plugin.treeCaptures();if(guard==null||!guard.watch(new Location(world,origin.x(),origin.y(),origin.z()),()->valid.getAsBoolean()&&unchanged(reads)))return;
            var proposals=new ArrayList<NativeTreeCapture.Change>(plan.size());
            for(var cell:plan)proposals.add(new NativeTreeCapture.Change(LocationUtils.toBlockPos(origin.x()+cell.pos().x(),origin.y()+cell.pos().y(),origin.z()+cell.pos().z()),treeState(cell,log,leaves).customBlockState().minecraftState()));
            NativeTreeCapture.propose(level,proposals,valid);return;
        }
        var changes=new ArrayList<BlockState>();
        for(var cell:plan) {
            var block=target.apply(cell.pos());
            var state=treeState(cell,log,leaves);
            BlockState snapshot=block.getState();snapshot.setBlockData(BlockStateUtils.fromBlockData(state.customBlockState().minecraftState()));changes.add(snapshot);
        }
        var event=new StructureGrowEvent(new Location(world,origin.x(),origin.y(),origin.z()),TreeType.TREE,bonemeal,null,changes);
        if(!event.callEvent() || !valid.getAsBoolean()) return;
        if(!unchanged(reads))return;
        var proposed=new LinkedHashMap<org.bukkit.block.Block,BlockState>();
        for(BlockState state:event.getBlocks()) {
            if(state.getWorld()!=world || !owned(world,state.getX(),state.getY(),state.getZ())) return;
            var block=state.getBlock();proposed.put(block,state);reads.putIfAbsent(block,block.getBlockData().clone());
        }
        record Written(BlockState before,BlockData after) { }
        var written=new ArrayList<Written>();
        try {
            for(BlockState state:proposed.values()) {
                if(!valid.getAsBoolean())throw new CancellationException("Pepper definitions changed during growth");
                var saved=state.getBlock().getState();
                if(!saved.getBlockData().equals(reads.get(state.getBlock())))throw new IllegalStateException("Pepper tree target changed during growth at "+state.getLocation());
                if(saved.getBlockData().equals(state.getBlockData()))continue;
                written.add(new Written(saved,state.getBlockData().clone()));
                if(!apply(state,UpdateFlags.UPDATE_ALL))throw new IllegalStateException("Pepper tree placement rejected at "+state.getLocation());
            }
            if(!valid.getAsBoolean())throw new CancellationException("Pepper definitions changed during growth");
        } catch(RuntimeException failure) {
            for(int index=written.size()-1;index>=0;index--) {
                var saved=written.get(index);
                if(saved.before.getBlock().getBlockData().equals(saved.after))try {
                    if(!apply(saved.before,UpdateFlags.UPDATE_CLIENTS))failure.addSuppressed(new IllegalStateException("Pepper tree rollback rejected at "+saved.before.getLocation()));
                } catch(RuntimeException rollback) {failure.addSuppressed(rollback);}
            }
            if(failure instanceof CancellationException&&failure.getSuppressed().length==0)return;throw failure;
        }
    }
    private static boolean unchanged(Map<org.bukkit.block.Block,BlockData> reads){for(var entry:reads.entrySet()){var block=entry.getKey();if(!owned(block.getWorld(),block.getX(),block.getY(),block.getZ())||!block.getBlockData().equals(entry.getValue()))return false;}return true;}
    private static ImmutableBlockState treeState(PepperTreePlan.Cell cell,BlockDefinition log,BlockDefinition leaves){return cell.log()?log.defaultState():leaves.defaultState().with(leaves.defaultState().<Integer>getProperty("distance"),cell.distance()).with(leaves.defaultState().<Boolean>getProperty("has_pepper"),cell.pepper());}
    private static boolean apply(BlockState state,int flags) {
        var custom=BlockStateUtils.getOptionalCustomBlockState(BlockStateUtils.blockDataToBlockState(state.getBlockData())).orElse(null);
        return custom!=null?CraftEngineBlocks.place(state.getLocation(),custom,flags,false):state.update(true,flags==UpdateFlags.UPDATE_ALL);
    }
    public static boolean owned(World world,int x,int y,int z) {return world.isChunkLoaded(x>>4,z>>4)&&Bukkit.isOwnedByCurrentRegion(new Location(world,x,y,z));}
}
