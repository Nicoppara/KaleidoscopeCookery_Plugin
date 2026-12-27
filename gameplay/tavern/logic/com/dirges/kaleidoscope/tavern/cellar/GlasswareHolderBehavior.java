package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.*;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;

public final class GlasswareHolderBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final KaleidoscopeTavernPlugin plugin;
    private int controllerId;
    public GlasswareHolderBehavior(BlockDefinition definition,KaleidoscopeTavernPlugin plugin){super(definition);this.plugin=plugin;}
    @Override public void initControllerId(int id){controllerId=id;}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new GlasswareHolderController(entity,plugin);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){return state.with(state.<Direction>getProperty("facing"),context.getHorizontalDirection().opposite());}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!plugin.isEnabled()||context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)||player.getGameMode()==GameMode.SPECTATOR
                ||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,new Location(world,pos.x(),pos.y(),pos.z())))return InteractionResult.FAIL;
        var hit=context.getClickedLocation();int slot=GlassHolderLayout.slot(hit.x()-pos.x(),hit.z()-pos.z());if(slot<0)return InteractionResult.FAIL;
        var storage=context.getLevel().storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos);var controller=entity==null?null:entity.controller.get(GlasswareHolderController.class,controllerId);
        return controller==null?InteractionResult.PASS:controller.interact(player,slot);
    }
}
