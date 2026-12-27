package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.item.Item;
import org.bukkit.inventory.EquipmentSlot;

/** Invisible physical halves keep water independently, with source partner-loss behavior. */
public final class BoardAnchorBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    public BoardAnchorBehavior(BlockDefinition block){super(block,block.defaultState().getProperty("waterlogged"));}
    @Override public void initControllerId(int index){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new BoardAnchorPart(entity);}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        if(context.getPlayer()==null||context.isSecondaryUseActive())return InteractionResult.PASS;
        var pos=context.getClickedPos();return BoardAnchors.interact(new org.bukkit.Location((org.bukkit.World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z()),(org.bukkit.entity.Player)context.getPlayer().platformPlayer(),context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND);
    }
    @Override public Item itemToPickup(World world,BlockPos pos,ImmutableBlockState state,net.momirealms.craftengine.core.entity.player.Player player){return BoardAnchors.item(new org.bukkit.Location((org.bukkit.World)world.platformWorld(),pos.x(),pos.y(),pos.z()));}
    @Override public Object updateShape(Object block,Object[] args){
        Object original=super.updateShape(block,args);var state=BlockStateUtils.getOptionalCustomBlockState(original).orElse(null);if(state==null)return original;
        var half=state.<DoubleBlockHalf>getProperty("half");boolean lower=state.get(half)==DoubleBlockHalf.LOWER;
        if(DirectionUtils.fromNMSDirection(args[updateShape$direction])!=(lower?Direction.UP:Direction.DOWN))return original;
        var neighbor=BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        return neighbor!=null&&neighbor.owner().value()==blockDefinition&&neighbor.get(half)!=state.get(half)?original:BlocksProxy.AIR$defaultState;
    }
    @Override public Object playerWillDestroy(Object block,Object[] args){return PairedBlockRemoval.destroy(blockDefinition,BlockStateUtils.getOptionalCustomBlockState(args[2]).orElseThrow().getProperty("half"),args);}
}
