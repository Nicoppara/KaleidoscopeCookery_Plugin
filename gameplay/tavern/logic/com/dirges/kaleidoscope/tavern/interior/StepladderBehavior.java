package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.block.behavior.DoubleHighBlockBehavior;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;

/** CE owns normal item placement/reversion; source halves retain their own water state. */
public final class StepladderBehavior extends WaterloggedBlockBehavior {
    private final DoubleHighBlockBehavior height;
    public final Property<DoubleBlockHalf> half;
    private final Property<Direction> facing;
    public StepladderBehavior(BlockDefinition definition,ConfigSection config){
        super(definition,definition.defaultState().getProperty("waterlogged"));
        height=DoubleHighBlockBehavior.FACTORY.create(definition,config);half=height.halfProperty;facing=definition.defaultState().getProperty("facing");
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        var next=height.updateStateForPlacement(context,super.updateStateForPlacement(context,state));
        return next==null?null:next.with(facing,context.getHorizontalDirection().opposite());
    }
    @Override public boolean hasMultiState(ImmutableBlockState state){return height.hasMultiState(state);}
    @Override public boolean canPlaceMultiState(WorldAccessor world,BlockPos pos,ImmutableBlockState state){return height.canPlaceMultiState(world,pos,state);}
    @Override public void placeMultiState(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);if(state==null)return;
        Object above=LocationUtils.above(args[1]);
        boolean wet=FluidStateProxy.INSTANCE.getType(BlockGetterProxy.INSTANCE.getFluidState(args[0],above))==FluidsProxy.WATER;
        LevelWriterProxy.INSTANCE.setBlock(args[0],above,state.with(half,DoubleBlockHalf.UPPER).with(waterloggedProperty,wet).customBlockState().minecraftState(),UpdateFlags.UPDATE_ALL);
    }
    @Override public Object updateShape(Object block,Object[] args){
        Object original=super.updateShape(block,args);var state=BlockStateUtils.getOptionalCustomBlockState(original).orElse(null);if(state==null)return original;
        var direction=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        boolean bottom=state.get(half)==DoubleBlockHalf.LOWER;
        if(direction!=(bottom?Direction.UP:Direction.DOWN))return original;
        var neighbor=BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        if(neighbor!=null&&neighbor.owner().value()==blockDefinition&&neighbor.get(half)!=state.get(half))return state.with(facing,neighbor.get(facing)).customBlockState().minecraftState();
        return BlocksProxy.AIR$defaultState;
    }
    @Override public Object playerWillDestroy(Object block,Object[] args){return PairedBlockRemoval.destroy(blockDefinition,half,args);}
}
