package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.pantry.OilPressApi;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.core.util.Direction;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.*;
import org.bukkit.entity.Player;

public final class AdvancedRackBehavior extends BukkitBlockBehavior implements EntityBlock,WorldlyContainerHolder {
    private final KaleidoscopeGrillingPlugin plugin;
    public AdvancedRackBehavior(BlockDefinition definition,KaleidoscopeGrillingPlugin plugin){super(definition);this.plugin=plugin;}
    @Override public void initControllerId(int id){if(id!=0)throw new IllegalArgumentException("Advanced rack requires the first controller slot");}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new AdvancedRackController(entity,plugin);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){return state;}
    @Override public void placeMultiState(Object block,Object[] args){
        com.dirges.kaleidoscope.runtime.block.PlacementFacing.apply(args,AdvancedRackController.class,AdvancedRackController::facing,plugin.getLogger());
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(context.getHand()!=InteractionHand.MAIN_HAND||context.getPlayer()==null)return InteractionResult.PASS;
        var pos=context.getClickedPos();var player=(Player)context.getPlayer().platformPlayer();var at=new Location((World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z());
        if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(at)||player.getGameMode()==GameMode.SPECTATOR||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,at))return InteractionResult.FAIL;
        var rack=OilPressApi.controller(at,AdvancedRackController.class);if(rack!=null)rack.open(player);return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public Object getContainer(Object block,Object[] args){var pos=LocationUtils.fromBlockPos(args[2]);var rack=OilPressApi.controller(new Location(LevelProxy.INSTANCE.getWorld(args[1]),pos.x(),pos.y(),pos.z()),AdvancedRackController.class);return rack==null?null:rack.container();}
}
