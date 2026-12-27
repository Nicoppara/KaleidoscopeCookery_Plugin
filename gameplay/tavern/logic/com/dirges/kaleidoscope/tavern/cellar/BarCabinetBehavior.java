package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.GameMode;

public class BarCabinetBehavior extends BukkitBlockBehavior implements EntityBlock,WorldlyContainerHolder {
    protected final KaleidoscopeTavernPlugin plugin;
    protected final Key profile;
    protected final Property<Direction> facing;
    protected final Property<String> position;
    public final boolean automation,comparator;
    public final double shapeInset;
    public BarCabinetBehavior(BlockDefinition definition,KaleidoscopeTavernPlugin plugin,ConfigSection data) {
        super(definition);this.plugin=plugin;profile=data.getNonNullIdentifier("item_profile");
        automation=data.getBoolean("automation",true);comparator=data.getBoolean("comparator_output",true);shapeInset=data.getDouble("shape_inset",.001);
        if(!Double.isFinite(shapeInset)||shapeInset<0||shapeInset>=8)throw new IllegalArgumentException("Cabinet shape inset must be in [0,8) pixels");
        facing=BlockBehaviorFactory.getProperty(data.path(),definition,"facing",Direction.class);position=BlockBehaviorFactory.getProperty(data.path(),definition,"position",String.class);
        if(!new java.util.HashSet<>(position.possibleValues()).equals(java.util.Set.of("single","left","middle","right")))throw new IllegalArgumentException("Bar cabinet requires its four source connection states");
    }
    @Override public void initControllerId(int id){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new BarCabinetController(entity,plugin,profile,comparator);}
    private BarCabinetController controller(org.bukkit.World world,BlockPos pos) {
        if(!plugin.cabinetItems().active()||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(new Location(world,pos.x(),pos.y(),pos.z())))return null;
        var storage=BukkitAdaptor.adapt(world).storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos);
        return entity==null?null:entity.controller.get(BarCabinetController.class,0);
    }
    private boolean connects(Object nativeState,Direction direction) {
        var state=BlockStateUtils.getOptionalCustomBlockState(nativeState).orElse(null);
        return state!=null&&state.owner().value()==blockDefinition&&state.get(facing)==direction;
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state) {
        Direction direction=context.getHorizontalDirection().opposite();var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        Direction left=direction.clockWise(),right=direction.counterClockWise();
        boolean a=neighbor(context,pos.relative(left),direction,world),b=neighbor(context,pos.relative(right),direction,world);
        return state.with(facing,direction).with(position,CabinetLayout.connection(a,b));
    }
    private boolean neighbor(BlockPlaceContext context,BlockPos pos,Direction direction,org.bukkit.World world) {
        return world.isChunkLoaded(pos.x()>>4,pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(new Location(world,pos.x(),pos.y(),pos.z()))
            &&connects(BlockGetterProxy.INSTANCE.getBlockState(context.getLevel().minecraftWorld(),LocationUtils.toBlockPos(pos)),direction);
    }
    @Override public Object updateShape(Object block,Object[] args) {
        if(!plugin.isEnabled())return args[0];
        var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);if(state==null)return args[0];
        Direction direction=state.get(facing),side=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        boolean left=side==direction.clockWise();if(!left&&side!=direction.counterClockWise())return args[0];
        String next=CabinetLayout.neighbor(state.get(position),left,connects(args[updateShape$neighborState],direction));
        return state.with(position,next).customBlockState().minecraftState();
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!plugin.isEnabled()||context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        var location=new Location(world,pos.x(),pos.y(),pos.z());
        if(player.getGameMode()==GameMode.SPECTATOR||!Bukkit.isOwnedByCurrentRegion(player)||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,location))return InteractionResult.FAIL;
        var controller=controller(world,pos);var hit=context.getClickedLocation();
        return controller!=null&&controller.interact(player,CabinetLayout.left(state.get(facing),hit.x()-pos.x(),hit.z()-pos.z()))?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.PASS;
    }
    @Override public Object getContainer(Object block,Object[] args){if(!automation)return null;var value=controller(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));return value==null?null:value.container();}
    @Override public boolean hasAnalogOutputSignal(Object block,Object[] args){return comparator;}
    @Override public int getAnalogOutputSignal(Object block,Object[] args){if(!comparator)return 0;var value=controller(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));return value==null?0:value.signal();}
}
