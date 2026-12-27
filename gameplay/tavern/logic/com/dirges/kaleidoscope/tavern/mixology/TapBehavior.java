package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.SignalGetterProxy;
import org.bukkit.*;
import org.bukkit.entity.Player;

public final class TapBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    private final KaleidoscopeTavernPlugin plugin;
    @SuppressWarnings("unchecked")
    public TapBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin) { super(definition, (Property<Boolean>) definition.getProperty("waterlogged")); this.plugin = plugin; }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new TapController(entity, plugin); }
    private TapController controller(World world, BlockPos pos) {
        if (!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(new Location(world, pos.x(), pos.y(), pos.z()))) return null;
        var entity = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos);
        return entity == null ? null : entity.controller.get(TapController.class, 0);
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Direction face = context.getClickedFace();
        if (face == Direction.UP || face == Direction.DOWN) face = context.getHorizontalDirection().opposite();
        var next=super.updateStateForPlacement(context,state);
        return next.with(next.<Direction>getProperty("facing"),face);
    }
    @Override public Object playerWillDestroy(Object block,Object[] args){
        var world=LevelProxy.INSTANCE.getWorld(args[0]);var pos=LocationUtils.fromBlockPos(args[1]);
        var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);
        if(state!=null){
            String variant=state.get(state.<Boolean>getProperty("open"))?"open":"close";
            var item=com.dirges.kaleidoscope.runtime.util.Items.create("show:kaleidoscope_tavern/tap/"+variant,1);
            if(item!=null)world.spawnParticle(Particle.ITEM,pos.x()+.5,pos.y()+.4,pos.z()+.5,24,.2,.2,.2,.08,item);
        }
        return args[2];
    }
    @Override public void neighborChanged(Object block, Object[] args) {
        var pos = LocationUtils.fromBlockPos(args[2]); var world = LevelProxy.INSTANCE.getWorld(args[1]);
        var controller = controller(world, pos);
        if (controller == null) return;
        boolean powered = SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1], args[2])
                || SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1], LocationUtils.toBlockPos(pos.above()));
        controller.powerChanged(powered);
    }
    @Override public void tick(Object block, Object[] args) {
        var pos = LocationUtils.fromBlockPos(args[2]);
        var world = LevelProxy.INSTANCE.getWorld(args[1]);
        var controller = controller(world, pos);
        if (controller != null) controller.scheduledExtraction();
    }
    // Vanilla wire connects to a signal-source block; the tap emits zero and remains only a receiver.
    @Override public boolean isSignalSource(Object block, Object[] args) { return true; }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var pos = context.getClickedPos(); var world = (World) context.getLevel().platformWorld();
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        var controller = controller(world, pos);
        if (controller == null) return InteractionResult.PASS;
        controller.interact(player); return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
