package com.dirges.kaleidoscope.cookery.furnishing;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import java.lang.ref.WeakReference;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;

final class BenchBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final DiningFurniture furniture;

    BenchBehavior(BlockDefinition block, DiningFurniture furniture) {
        super(block);
        this.furniture = furniture;
    }

    private static boolean bamboo(ImmutableBlockState state) { return state.getProperty("locked") != null; }
    private static boolean locked(ImmutableBlockState state) {
        return bamboo(state) && state.get(state.<Boolean>getProperty("locked"));
    }
    private static Direction facing(ImmutableBlockState state) { return state.get(state.<Direction>getProperty("facing")); }
    private static Direction negative(ImmutableBlockState state) {
        return facing(state).axis() == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
    }

    static double[][] shape(ImmutableBlockState state) {
        boolean alongX = negative(state) == Direction.WEST;
        if (!bamboo(state)) return alongX ? new double[][]{{0,0,3,16,8,13}} : new double[][]{{3,0,0,13,8,16}};
        int part = state.get(state.<Integer>getProperty("position"));
        int start = part == 1 || part == 2 ? 0 : 2;
        int end = part == 2 || part == 3 ? 16 : 14;
        int back = facing(state) == Direction.NORTH || facing(state) == Direction.WEST ? 13 : 2;
        return alongX ? new double[][]{{start,0,2,end,8,14},{start,8,back,end,18,back+1}}
                : new double[][]{{2,0,start,14,8,end},{back,8,start,back+1,18,end}};
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var direction = context.getHorizontalDirection().opposite();
        if (!bamboo(state)) direction = direction.axis() == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        state = state.with(state.<Direction>getProperty("facing"), direction);
        if (bamboo(state) && context.getPlayer() != null
                && ((Player) context.getPlayer().platformPlayer()).isSneaking())
            return state.with(state.<Boolean>getProperty("locked"), true);
        return connect(context.getLevel().minecraftWorld(), context.getClickedPos(), state);
    }
    @Override public Object updateShape(Object block, Object[] args) {
        var state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (state == null || locked(state) || DirectionUtils.fromNMSDirection(args[updateShape$direction]).axis() != negative(state).axis())
            return args[0];
        return connect(args[updateShape$level], LocationUtils.fromBlockPos(args[updateShape$blockPos]), state)
                .customBlockState().minecraftState();
    }
    private ImmutableBlockState connect(Object level, BlockPos pos, ImmutableBlockState state) {
        var side = negative(state);
        boolean left = neighbor(level, pos.relative(side), side);
        boolean right = neighbor(level, pos.relative(side.opposite()), side);
        int part = left ? (right ? 2 : 1) : (right ? 3 : 0);
        return state.with(state.<Integer>getProperty("position"), part);
    }
    private boolean neighbor(Object level, BlockPos pos, Direction side) {
        if (!RegionBlockAccess.owned(LevelProxy.INSTANCE.getWorld(level), pos)) return false;
        var raw = BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.toBlockPos(pos));
        var other = BlockStateUtils.getNullableCustomBlockState(raw);
        return other != null && other.owner().value() == blockDefinition && !locked(other) && negative(other) == side;
    }

    @Override public void initControllerId(int id) {}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new Seat(entity); }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND
                || context.getPlayer().isSecondaryUseActive()) return InteractionResult.PASS;
        var player = (Player) context.getPlayer().platformPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var world = (World) context.getLevel().platformWorld();
        var pos = context.getClickedPos();
        var seat = RegionBlockAccess.interactive(world, pos, Seat.class);
        if (seat == null || seat.mounting) return InteractionResult.PASS;
        var occupied = seat.body.get();
        if (occupied != null && occupied.isValid()) return InteractionResult.PASS;
        seat.mounting = true;
        try {
            var body = furniture.sit(RegionBlockAccess.location(world, pos), state, facing(state), player);
            if (body == null) return InteractionResult.FAIL;
            seat.body = new WeakReference<>(body);
            return InteractionResult.SUCCESS_AND_CANCEL;
        } finally {
            seat.mounting = false;
        }
    }

    private final class Seat extends BlockEntityController {
        // DiningFurniture owns a strong reference only while the seat is in use.
        private WeakReference<ItemDisplay> body = new WeakReference<>(null);
        private boolean mounting;
        Seat(BlockEntity entity) { super(entity); }
        @Override public void onRemove() { release(); }
        @Override public void onUnload() { release(); }
        private void release() { furniture.release(body.get()); body.clear(); }
    }
}
