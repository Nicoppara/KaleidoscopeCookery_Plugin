package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;

/** Source pendant placement starts at the upper cell and creates its lit half below. */
public final class PendantLampBehavior extends BukkitBlockBehavior {
    public final Property<DoubleBlockHalf> half;
    private final Orientation orientation;

    // World Liquor stores only the two distinct rotations of its symmetric lamps.
    record Orientation(Property<Direction> facing, Property<String> axis) {
        Orientation {
            if (facing == null && axis == null) throw new IllegalArgumentException("Pendant lamp requires facing or lamp_axis");
        }

        Direction read(ImmutableBlockState state) {
            if (facing != null) return state.get(facing);
            return "x".equals(state.get(axis)) ? Direction.EAST : Direction.NORTH;
        }

        ImmutableBlockState write(ImmutableBlockState state, Direction direction) {
            if (facing != null) return state.with(facing, direction);
            return state.with(axis, direction.axis() == Direction.Axis.X ? "x" : "z");
        }
    }

    Direction direction(ImmutableBlockState state) { return orientation.read(state); }

    public PendantLampBehavior(BlockDefinition definition,ConfigSection config){
        super(definition);
        half=BlockBehaviorFactory.getProperty(config.path(),definition,"half",DoubleBlockHalf.class);
        var state = definition.defaultState();
        orientation = new Orientation(state.getProperty("facing"), state.getProperty("lamp_axis"));
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        var world=context.getLevel();var pos=context.getClickedPos();
        if(pos.y()<=world.worldHeight().getMinBuildHeight()+1||!world.getBlock(pos.below()).canBeReplaced(context))return null;
        return orientation.write(state,context.getHorizontalDirection()).with(half,DoubleBlockHalf.UPPER);
    }
    @Override public boolean hasMultiState(ImmutableBlockState state){return state.get(half)==DoubleBlockHalf.UPPER;}
    @Override public boolean canPlaceMultiState(WorldAccessor world,BlockPos pos,ImmutableBlockState state){return pos.y()>world.worldHeight().getMinBuildHeight()+1&&world.getBlockState(pos.below()).isAir();}
    @Override public void placeMultiState(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);if(state==null)return;
        LevelWriterProxy.INSTANCE.setBlock(args[0],LocationUtils.below(args[1]),state.with(half,DoubleBlockHalf.LOWER).customBlockState().minecraftState(),UpdateFlags.UPDATE_ALL);
    }
    @Override public Object updateShape(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);if(state==null)return args[0];
        boolean lower=state.get(half)==DoubleBlockHalf.LOWER;
        if(DirectionUtils.fromNMSDirection(args[updateShape$direction])!=(lower?Direction.UP:Direction.DOWN))return args[0];
        var neighbor=BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        if(neighbor!=null&&neighbor.owner().value()==blockDefinition&&neighbor.get(half)!=state.get(half))return orientation.write(state,direction(neighbor)).customBlockState().minecraftState();
        return BlocksProxy.AIR$defaultState;
    }
    @Override public Object playerWillDestroy(Object block,Object[] args){return PairedBlockRemoval.destroy(blockDefinition,half,args);}
}
