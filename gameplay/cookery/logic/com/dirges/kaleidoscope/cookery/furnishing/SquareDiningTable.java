package com.dirges.kaleidoscope.cookery.furnishing;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldAccessor;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/** The clicked corner is the right near one. Bit 0 steps left, bit 1 steps forward. */
final class SquareDiningTable extends BukkitBlockBehavior implements EntityBlock {
    private final ModulePlugin plugin;
    private final Property<Direction> facing;
    private final Property<Integer> corner;

    SquareDiningTable(BlockDefinition block, ModulePlugin plugin) {
        super(block);
        this.plugin = plugin;
        facing = block.defaultState().getProperty("facing");
        corner = block.defaultState().getProperty("corner");
    }

    private static BlockPos offset(BlockPos at, Direction forward, int part) {
        if ((part & 1) != 0) at = at.relative(forward.counterClockWise());
        if ((part & 2) != 0) at = at.relative(forward);
        return at;
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var world = (World) context.getLevel().platformWorld();
        var player = context.getPlayer() == null ? null : (Player) context.getPlayer().platformPlayer();
        if (!plugin.isEnabled() || player != null && !Bukkit.isOwnedByCurrentRegion(player)) return null;
        var forward = context.getHorizontalDirection();
        for (int part = 0; part < 4; part++) {
            var pos = offset(context.getClickedPos(), forward, part);
            if (!RegionBlockAccess.owned(world, pos)) return null;
            var at = RegionBlockAccess.location(world, pos);
            if (!world.getWorldBorder().isInside(at) || !context.getLevel().getBlock(pos).canBeReplaced(context)) return null;
            if (player != null && !plugin.context().protection().allowed(player, Action.PLACE, at)) return null;
            var top = new BoundingBox(pos.x(), pos.y() + .75, pos.z(), pos.x()+1, pos.y()+1, pos.z()+1);
            if (!world.getNearbyEntities(top, e -> e instanceof LivingEntity && !e.isDead()
                    && (!(e instanceof Player actor) || actor.getGameMode() != org.bukkit.GameMode.SPECTATOR)).isEmpty())
                return null;
        }
        return state.with(facing, forward).with(corner, 0);
    }

    @Override public boolean hasMultiState(ImmutableBlockState state) { return state.get(corner) == 0; }
    @Override public boolean canPlaceMultiState(WorldAccessor world, BlockPos pos, ImmutableBlockState state) {
        if (!hasMultiState(state)) return false;
        for (int part = 1; part < 4; part++) {
            if (!world.getBlockState(offset(pos, state.get(facing), part)).replaceable()) return false;
        }
        return true;
    }
    @Override public void placeMultiState(Object block, Object[] args) {
        var state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        if (state == null || !hasMultiState(state)) return;
        var anchor = LocationUtils.fromBlockPos(args[1]);
        for (int part = 1; part < 4; part++) {
            var pos = offset(anchor, state.get(facing), part);
            var raw = state.with(corner, part).customBlockState().minecraftState();
            LevelWriterProxy.INSTANCE.setBlock(args[0], LocationUtils.toBlockPos(pos), raw, UpdateFlags.UPDATE_ALL);
        }
    }

    // Breaking any corner removes all four. Check all four before CE can commit the first removal.
    boolean mayBreak(Player player, org.bukkit.block.Block block, ImmutableBlockState state) {
        var origin = new BlockPos(block.getX(), block.getY(), block.getZ());
        var direction = state.get(facing);
        var anchor = offset(origin, direction.opposite(), state.get(corner));
        for (int part = 0; part < 4; part++) {
            var pos = offset(anchor, direction, part);
            var at = RegionBlockAccess.location(block.getWorld(), pos);
            if (!RegionBlockAccess.stored(at) || !plugin.context().protection().allowed(player, Action.BREAK, at))
                return false;
        }
        return true;
    }

    @Override public void initControllerId(int id) {}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new Part(entity); }

    // No ticker. Mark the other three controllers before removal to avoid cascading drops.
    private final class Part extends BlockEntityController {
        private boolean clearing;
        Part(BlockEntity entity) { super(entity); }
        @Override public void onRemove() {
            if (clearing || blockEntity.world == null) return;
            clearing = true;
            var state = blockEntity.blockState;
            var world = (World) blockEntity.world.world().platformWorld();
            var direction = state.get(facing);
            var anchor = offset(blockEntity.pos, direction.opposite(), state.get(corner));
            for (int part = 0; part < 4; part++) {
                if (part == state.get(corner)) continue;
                var pos = offset(anchor, direction, part);
                if (!RegionBlockAccess.owned(world, pos)) continue;
                var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
                var current = CraftEngineBlocks.getCustomBlockState(block);
                if (current == null || current.owner().value() != blockDefinition
                        || current.get(facing) != direction || current.get(corner) != part) continue;
                var sibling = RegionBlockAccess.existing(world, pos, Part.class);
                if (sibling != null) sibling.clearing = true;
                if (!CraftEngineBlocks.remove(block, null, false, false, false) && sibling != null)
                    sibling.clearing = false;
            }
        }
    }
}
