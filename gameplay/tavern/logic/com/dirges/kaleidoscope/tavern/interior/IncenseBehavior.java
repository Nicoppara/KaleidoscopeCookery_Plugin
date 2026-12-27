package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import org.bukkit.*;
import org.bukkit.event.block.BlockRedstoneEvent;
import java.util.Locale;

public final class IncenseBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final KaleidoscopeTavernPlugin plugin;
    private final Property<Boolean> open,powered;
    private final Particle large;
    private final double offset,range;
    public IncenseBehavior(BlockDefinition definition,KaleidoscopeTavernPlugin plugin,ConfigSection config){
        super(definition);this.plugin=plugin;open=definition.defaultState().getProperty("open");powered=definition.defaultState().getProperty("powered");
        String particle=config.getString("native_large_particle","");large=particle.isEmpty()?null:Particle.valueOf(particle.toUpperCase(Locale.ROOT));
        offset=config.getDouble("large_y_offset",-2);range=config.getDouble("large_y_range",16);
        if(!Double.isFinite(offset)||!Double.isFinite(range)||Math.abs(offset)>64||range<=0||range>64)throw new IllegalArgumentException("Invalid incense particle bounds");
        if(large!=null&&large.getDataType()!=Void.class)throw new IllegalArgumentException("Incense needs a simple native particle provider");
    }
    private boolean active(){return plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    @Override public void initControllerId(int id){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new IncenseController(entity,plugin,plugin.incenseParticles(),large,offset,range);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        if(!active())return null;boolean signal=SignalGetterProxy.INSTANCE.hasNeighborSignal(context.getLevel().minecraftWorld(),LocationUtils.toBlockPos(context.getClickedPos()));
        var facing=state.<Direction>getProperty("facing");
        return (facing==null?state:state.with(facing,context.getHorizontalDirection().opposite())).with(open,signal).with(powered,signal);
    }
    @Override public void placeMultiState(Object block,Object[] args){
        com.dirges.kaleidoscope.runtime.block.PlacementFacing.apply(args,IncenseController.class,IncenseController::facing,plugin.getLogger());
    }
    private IncenseBurnCycle.Mode mode(ImmutableBlockState state){return IncenseBurnCycle.Mode.of(state.get(open),state.get(powered));}
    private boolean set(Object level,Object pos,ImmutableBlockState before,IncenseBurnCycle.Mode mode){return LevelWriterProxy.INSTANCE.setBlock(level,pos,before.with(open,mode.open()).with(powered,mode.powered()).customBlockState().minecraftState(),UpdateFlags.UPDATE_CLIENTS);}
    private static void sound(World world,net.momirealms.craftengine.core.world.BlockPos pos,boolean open){world.playSound(new Location(world,pos.x()+.5,pos.y()+.5,pos.z()+.5),open?"minecraft:block.stone_button.click_on":"minecraft:block.stone_button.click_off",SoundCategory.BLOCKS,1,1);}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        if(!active()||context.getPlayer()==null)return InteractionResult.PASS;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();World world=(World)context.getLevel().platformWorld();var location=new Location(world,pos.x(),pos.y(),pos.z());
        if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(location)||player.getGameMode()==GameMode.SPECTATOR)return InteractionResult.FAIL;
        long generation=plugin.contentGeneration(),activation=plugin.activation();
        if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)||!active()||plugin.contentGeneration()!=generation||plugin.activation()!=activation
                ||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world||CraftEngineBlocks.getCustomBlockState(location.getBlock())!=state)return InteractionResult.FAIL;
        var next=mode(state).toggle();if(set(context.getLevel().minecraftWorld(),LocationUtils.toBlockPos(pos),state,next))sound(world,pos,next.open());
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public void neighborChanged(Object block,Object[] args){
        if(!active())return;World world=LevelProxy.INSTANCE.getWorld(args[1]);var pos=LocationUtils.fromBlockPos(args[2]);
        if(!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return;
        var target=world.getBlockAt(pos.x(),pos.y(),pos.z());var state=CraftEngineBlocks.getCustomBlockState(target);if(state==null||state.owner().value()!=blockDefinition)return;
        boolean signal=SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1],args[2]);var before=mode(state);if(signal==before.powered())return;
        long generation=plugin.contentGeneration(),activation=plugin.activation();var event=new BlockRedstoneEvent(target,before.powered()?15:0,signal?15:0);event.callEvent();
        if(!active()||plugin.contentGeneration()!=generation||plugin.activation()!=activation||CraftEngineBlocks.getCustomBlockState(target)!=state)return;
        var next=before.power(event.getNewCurrent()>0);if(next==before)return;
        if(set(args[1],args[2],state,next)&&next.open()!=before.open())sound(world,pos,next.open());
    }
}
