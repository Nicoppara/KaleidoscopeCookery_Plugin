package net.kaleidoscope.lib.gameplayadapter;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;

// Since 26.4 SOURCE and LEVEL belong to a single fluid registry entry.
public final class OilFluid extends WaterFluid {
    private volatile BlockState[] blocks;
    private volatile ResourceKey<Item> bucket;

    private OilFluid() {
        super(Fluid.Properties.of().explosionResistance(1).drag(.8f).fallDistanceMultiplier(.5f).pathfindable());
    }

    // The CE carrier still encodes the falling column as legacy levels 8 through 15.
    public FluidState getSource(boolean falling) { return getSource(); }
    public FluidState getFlowing(int amount, boolean falling) { return getFlowing(falling ? 8 : amount); }

    static Map<String,Object> create() {
        var oil = new OilFluid();
        return Map.of("source", oil, "flowing", oil);
    }

    static void bind(Object source, Object flowing, Object item, Object[] states) {
        if (source != flowing || states.length != 16) throw new IllegalArgumentException("Invalid unified oil states");
        var oil = (OilFluid) source;
        var mapped = new BlockState[16];
        for (int i = 0; i < mapped.length; i++) mapped[i] = (BlockState) java.util.Objects.requireNonNull(states[i]);
        oil.bucket = BuiltInRegistries.ITEM.getResourceKey((Item) item).orElseThrow();
        oil.blocks = mapped;
    }

    @Override public ResourceKey<Item> getBucket() { return bucket; }
    @Override public boolean canBeReplacedWith(FluidState state, BlockGetter world, BlockPos pos, FluidState other, Direction side) {
        return side == Direction.DOWN && other.getType() != this;
    }
    @Override public BlockState createLegacyBlock(FluidState state) {
        var bound = blocks;
        if (bound == null) throw new IllegalStateException("Oil states are not bound");
        return bound[getLegacyLevel(state)];
    }
    @Override protected boolean canConvertToSource(net.minecraft.server.level.ServerLevel world) { return false; }
    @Override public void animateTick(Level level, BlockPos pos, FluidState state, net.minecraft.util.RandomSource random) {}
    @Override protected void entityInside(Level world, BlockPos pos, net.minecraft.world.entity.Entity entity,
                                          net.minecraft.world.entity.InsideBlockEffectApplier effects) {}
}
