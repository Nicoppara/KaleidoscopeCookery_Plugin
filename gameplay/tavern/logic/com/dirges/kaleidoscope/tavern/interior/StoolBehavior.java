package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;

/** CE supplies mounting, dismounting and waterlogging; the block owns its seat lifecycle. */
public class StoolBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    protected final StoolSeats seats;
    protected final SeatConfig seat;
    public final Key body;
    private final boolean palette;
    private int controllerId;
    public StoolBehavior(BlockDefinition definition, StoolSeats seats, ConfigSection config) {
        super(definition, definition.defaultState().getProperty("waterlogged"));
        this.seats=seats;
        String model=config.getString("body","");body=model.isEmpty()?null:Key.of(model);
        palette=config.getBoolean("palette",false);
        this.seat=SeatConfig.fromConfig(config.getNonNullValue("seat","map"));
        var position=seat.position();
        // Keep mounting inside the block's owning chunk, including boundary blocks.
        if(!Float.isFinite(position.x)||!Float.isFinite(position.y)||!Float.isFinite(position.z)||!Float.isFinite(seat.yRot())
                ||Math.abs(position.x)>=.5||Math.abs(position.z)>=.5||position.y<-.6||position.y>1.4
                ||!Float.isNaN(seat.forcePlayerRotation())&&!Float.isFinite(seat.forcePlayerRotation()))throw new IllegalArgumentException("Invalid stool seat position/rotation");
    }
    @Override public void initControllerId(int id){controllerId=id;}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new StoolController(entity,seats,seat,body,palette);}
    @Override public net.momirealms.craftengine.core.item.Item itemToPickup(net.momirealms.craftengine.core.world.World world,net.momirealms.craftengine.core.world.BlockPos pos,ImmutableBlockState state,net.momirealms.craftengine.core.entity.player.Player player){
        var entity=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt((org.bukkit.World)world.platformWorld()).storageWorld().getBlockEntityAtIfLoaded(pos,false);
        var stool=entity==null?null:entity.controller.get(StoolController.class,0);
        return !palette||stool==null?super.itemToPickup(world,pos,state,player):net.momirealms.craftengine.core.item.Item.byId(Key.of(stool.itemId()));
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        if (body != null) return useWithoutItem(context, state);
        if (context.getPlayer() == null || !blockDefinition.id().asString().startsWith("kaleidoscope_world_liquor:bar_stool_"))
            return InteractionResult.PASS;
        var player = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
        return player.getInventory().getItemInMainHand().isEmpty() ? useWithoutItem(context, state) : InteractionResult.PASS;
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state) {
        var next=super.updateStateForPlacement(context,state);
        if (next == null) return null;
        var facing = next.<Direction>getProperty("facing");
        return facing == null ? next : next.with(facing, context.getHorizontalDirection().opposite());
    }
    @Override public InteractionResult useWithoutItem(UseOnContext context,ImmutableBlockState state) {
        if(!seats.active()||context.getPlayer()==null)return InteractionResult.PASS;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();
        var world=(org.bukkit.World)context.getLevel().platformWorld();
        if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)
                ||player.getGameMode()==GameMode.SPECTATOR||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.SIT,new Location(world,pos.x(),pos.y(),pos.z())))return InteractionResult.FAIL;
        var storage=context.getLevel().storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos);
        var controller=entity==null?null:entity.controller.get(StoolController.class,controllerId);
        return controller!=null&&controller.sit(context.getPlayer())?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.PASS;
    }
}
