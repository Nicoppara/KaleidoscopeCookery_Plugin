package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;

final class BowlStandBehavior extends WaterloggedBlockBehavior implements EntityBlock, WorldlyContainerHolder {
    private final ModulePlugin plugin;
    BowlStandBehavior(BlockDefinition definition, ModulePlugin plugin) {
        super(definition, definition.defaultState().getProperty("waterlogged"));
        this.plugin = plugin;
    }
    static double[][] shape(ImmutableBlockState state) {
        var face = state.get(state.<Direction>getProperty("facing"));
        return face == Direction.EAST || face == Direction.WEST
                ? new double[][]{{1,0,2,15,5,14}} : new double[][]{{2,0,1,14,5,15}};
    }

    @Override public void initControllerId(int id) {}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new BowlStand(entity,plugin); }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var next = super.updateStateForPlacement(context, state);
        return next == null ? null : next.with(state.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite());
    }
    private static BowlStand controller(Object[] args) {
        return RegionBlockAccess.interactive(LevelProxy.INSTANCE.getWorld(args[1]),
                LocationUtils.fromBlockPos(args[2]), BowlStand.class);
    }
    @Override public Object getContainer(Object block, Object[] args) {
        var stand = controller(args);
        return stand == null ? null : stand.handle();
    }
    @Override public void neighborChanged(Object block, Object[] args) {
        var stand = controller(args);
        if (stand != null) stand.neighborChanged();
    }
    @Override public boolean hasAnalogOutputSignal(Object block, Object[] args) { return true; }
    @Override public int getAnalogOutputSignal(Object block, Object[] args) {
        var stand = controller(args);
        return stand == null ? 0 : stand.signal();
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var player = (Player) context.getPlayer().platformPlayer();
        var world = (World) context.getLevel().platformWorld();
        var pos = context.getClickedPos();
        if (!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player) || !RegionBlockAccess.owned(world, pos)
                || player.getGameMode() == GameMode.SPECTATOR
                || !plugin.context().protection().allowed(player, Action.OPEN_CONTAINER, RegionBlockAccess.location(world, pos)))
            return InteractionResult.FAIL;
        var stand = RegionBlockAccess.interactive(world, pos, BowlStand.class);
        return stand != null && stand.use(player) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }
}
