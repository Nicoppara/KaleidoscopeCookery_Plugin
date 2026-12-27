package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.block.behavior.DoubleHighBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldAccessor;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** CE owns placement and rollback. Only the matching half of this colour is its partner. */
final class ColdStorageBehavior extends BukkitBlockBehavior implements EntityBlock, WorldlyContainerHolder {
    private final ModulePlugin plugin;
    private final DoubleHighBlockBehavior height;
    private final Property<Direction> facing;

    ColdStorageBehavior(BlockDefinition definition, ConfigSection data, ModulePlugin plugin) {
        super(definition);
        this.plugin = plugin;
        height = DoubleHighBlockBehavior.FACTORY.create(definition, data);
        facing = definition.defaultState().getProperty("facing");
    }

    @Override public void initControllerId(int id) {}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new ColdStorage(entity, plugin, entity.blockState.get(height.halfProperty) == DoubleBlockHalf.UPPER);
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var world = (World) context.getLevel().platformWorld();
        var above = context.getClickedPos().relative(Direction.UP);
        if (!RegionBlockAccess.owned(world, above)) return null;
        if (context.getPlayer() != null) {
            var player = (Player) context.getPlayer().platformPlayer();
            if (!Bukkit.isOwnedByCurrentRegion(player)
                    || !plugin.context().protection().allowed(player, Action.PLACE, RegionBlockAccess.location(world, above))) return null;
        }
        var next = height.updateStateForPlacement(context, state);
        return next == null ? null : next.with(facing, context.getHorizontalDirection().opposite());
    }
    @Override public boolean hasMultiState(ImmutableBlockState state) { return height.hasMultiState(state); }
    @Override public boolean canPlaceMultiState(WorldAccessor world, BlockPos pos, ImmutableBlockState state) {
        return height.canPlaceMultiState(world, pos, state);
    }
    @Override public void placeMultiState(Object block, Object[] args) {
        var state = BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);
        if (state == null) return;
        var upper = state.with(height.halfProperty, DoubleBlockHalf.UPPER).customBlockState().minecraftState();
        LevelWriterProxy.INSTANCE.setBlock(args[0], LocationUtils.above(args[1]), upper, UpdateFlags.UPDATE_ALL);
    }
    @Override public Object updateShape(Object block, Object[] args) {
        Object raw = super.updateShape(block, args);
        var state = BlockStateUtils.getOptionalCustomBlockState(raw).orElse(null);
        if (state == null) return raw;
        var half = state.get(height.halfProperty);
        var direction = DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if (direction != (half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN)) return raw;
        var other = BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        return other != null && other.owner().value() == blockDefinition && other.get(height.halfProperty) != half
                ? raw : BlocksProxy.AIR$defaultState;
    }
    @Override public Object playerWillDestroy(Object block, Object[] args) {
        var state = BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);
        if (state == null || state.get(height.halfProperty) != DoubleBlockHalf.UPPER) return args[2];
        var actor = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if (!Bukkit.isOwnedByCurrentRegion(actor) || actor.getGameMode() != GameMode.CREATIVE) return args[2];
        var below = LocationUtils.below(args[1]);
        var lower = BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(args[0], below)).orElse(null);
        if (lower != null && lower.owner().value() == blockDefinition && lower.get(height.halfProperty) == DoubleBlockHalf.LOWER) {
            LevelWriterProxy.INSTANCE.setBlock(args[0], below, BlocksProxy.AIR$defaultState,
                    UpdateFlags.UPDATE_NEIGHBORS | UpdateFlags.UPDATE_CLIENTS | UpdateFlags.UPDATE_SUPPRESS_DROPS);
        }
        return args[2];
    }
    @Override public Object getContainer(Object block, Object[] args) {
        var controller = RegionBlockAccess.interactive(LevelProxy.INSTANCE.getWorld(args[1]),
                LocationUtils.fromBlockPos(args[2]), ColdStorage.class);
        return controller == null ? null : controller.handle();
    }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var player = (Player) context.getPlayer().platformPlayer();
        var world = (World) context.getLevel().platformWorld();
        var pos = context.getClickedPos();
        if (!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player) || !RegionBlockAccess.owned(world, pos)
                || player.getGameMode() == GameMode.SPECTATOR
                || !plugin.context().protection().allowed(player, Action.OPEN_CONTAINER, RegionBlockAccess.location(world, pos)))
            return InteractionResult.FAIL;
        var controller = RegionBlockAccess.interactive(world, pos, ColdStorage.class);
        if (controller == null || !controller.live()) return InteractionResult.FAIL;
        controller.open(player);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
