package com.dirges.kaleidoscope.worldliquor.freezer;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.worldliquor.bootstrap.KaleidoscopeWorldLiquorPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

public final class FreezerBehavior extends BukkitBlockBehavior implements EntityBlock,WorldlyContainerHolder {
    private final KaleidoscopeWorldLiquorPlugin plugin;
    private final net.momirealms.craftengine.core.block.property.Property<Direction> facing;
    private final net.momirealms.craftengine.core.block.property.Property<Boolean> open;

    public FreezerBehavior(BlockDefinition definition, KaleidoscopeWorldLiquorPlugin plugin) {
        super(definition);
        this.plugin = plugin;
        facing = definition.defaultState().getProperty("facing");
        open = definition.defaultState().getProperty("open");
    }

    private static FreezerController fromLevel(Object[] args) {
        return controller(LevelProxy.INSTANCE.getWorld(args[1]), LocationUtils.fromBlockPos(args[2]));
    }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new FreezerController(entity,plugin); }
    public static FreezerController controller(org.bukkit.World world,BlockPos pos) {
        return RegionBlockAccess.interactive(world, pos, FreezerController.class);
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state) {
        Object level=context.getLevel().minecraftWorld(), pos=LocationUtils.toBlockPos(context.getClickedPos());
        boolean powered=SignalGetterProxy.INSTANCE.hasNeighborSignal(level,pos);
        return state.with(facing,context.getHorizontalDirection()).with(open,powered && !FreezerNative.blocked(level,pos));
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context,ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer()==null) return InteractionResult.PASS;
        Player player=(Player)context.getPlayer().platformPlayer(); var pos=context.getClickedPos();
        var world=(org.bukkit.World)context.getLevel().platformWorld(); Location location=new Location(world,pos.x(),pos.y(),pos.z());
        if (player.getGameMode()==GameMode.SPECTATOR || !Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(location)
                || !BukkitCraftEngine.instance().antiGriefProvider().test(player,Flag.INTERACT,location)) return InteractionResult.FAIL;
        var controller=controller(world,pos);
        return controller!=null && controller.interact(player,context.getHand()==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND)
                ?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.PASS;
    }
    @Override public void neighborChanged(Object block,Object[] args) {
        var controller=fromLevel(args);
        if (controller!=null) controller.powerChanged(SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1],args[2]));
    }
    @Override public Object getContainer(Object block,Object[] args) {
        var controller=fromLevel(args); return controller==null?null:controller.container();
    }
    @Override public boolean hasAnalogOutputSignal(Object block,Object[] args) { return true; }
    @Override public int getAnalogOutputSignal(Object block,Object[] args) {
        var controller=fromLevel(args); return controller==null?0:controller.signal();
    }
    @Override public Object playerWillDestroy(Object block,Object[] args) {
        Player player=ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if (player.getGameMode()==GameMode.CREATIVE) { var controller=controller(LevelProxy.INSTANCE.getWorld(args[0]),LocationUtils.fromBlockPos(args[1])); if (controller!=null) controller.suppressDrops(true); }
        return args[2];
    }
}
