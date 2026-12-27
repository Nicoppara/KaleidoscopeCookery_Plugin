package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import java.util.List;

/** Source counters have full-block collision and neither a seat nor waterlogging. */
public final class BarCounterBehavior extends ConnectedDecorationBehavior {
    public BarCounterBehavior(BlockDefinition definition,AddonPlugin plugin){super(definition,plugin,BarCounterBehavior.class,plugin::isEnabled);}

    @Override List<BlockPos> neighbors(BlockPos pos, Direction facing) {
        return List.of(pos.relative(facing.clockWise()), pos.relative(facing.counterClockWise()),
                pos.relative(facing), pos.relative(facing.opposite()));
    }

    @Override boolean needsUpdate(Direction facing, String connection, Direction side) {
        return side.axis().isHorizontal();
    }

    @Override ImmutableBlockState connect(ImmutableBlockState state, SofaRules.Neighbor[] neighbors) {
        var facing = state.<Direction>getProperty("facing");
        var layout = layout(state.get(facing), neighbors[0] != null, neighbors[1] != null,
                neighbors[2] != null, neighbors[3] != null);
        return state.with(facing, layout.facing()).with(state.<String>getProperty("connection"), layout.connection());
    }

    record Layout(Direction facing, String connection) {}

    // Countertops meet along occupied edges even when placed from opposite sides.
    // The six source models have no T or cross. Prefer a straight run at a junction.
    static Layout layout(Direction facing, boolean left, boolean right, boolean front, boolean back) {
        if (left && right) return new Layout(facing, "middle");
        if (front && back) return new Layout(facing.clockWise(), "middle");
        if (left || right) {
            if (front) return new Layout(facing, left ? "right_corner" : "left_corner");
            if (back) return new Layout(facing.opposite(), left ? "left_corner" : "right_corner");
            return new Layout(facing, left ? "right" : "left");
        }
        if (front || back) return new Layout(facing.clockWise(), front ? "left" : "right");
        return new Layout(facing, "single");
    }
}
