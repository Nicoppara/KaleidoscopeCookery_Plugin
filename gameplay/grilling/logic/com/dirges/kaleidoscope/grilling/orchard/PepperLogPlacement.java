package com.dirges.kaleidoscope.grilling.orchard;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;

public final class PepperLogPlacement extends BukkitBlockBehavior {
    private final net.momirealms.craftengine.core.block.property.Property<Direction.Axis> axis;

    public PepperLogPlacement(BlockDefinition block) {
        super(block);
        axis = block.defaultState().getProperty("axis");
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state) {return state.with(axis,context.getClickedFace().axis());}
}
