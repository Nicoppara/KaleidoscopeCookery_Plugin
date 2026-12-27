package com.dirges.kaleidoscope.nether.gardening;

import com.dirges.kaleidoscope.runtime.block.FruitVineBehavior;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;

public final class NetherVineBehavior extends FruitVineBehavior {
    private static final String NAMESPACE = "kaleidoscope_nether:";
    public static final Profile TWISTING = vine("twisting", "warped_fruit", Direction.UP);
    public static final Profile WEEPING = vine("weeping", "crimson_fruit", Direction.DOWN);

    private static Profile vine(String kind, String fruit, Direction growth) {
        String head = NAMESPACE + kind + "_cave_vines";
        return new Profile(head, head + "_plant", NAMESPACE + fruit, growth, false);
    }

    public NetherVineBehavior(BlockDefinition block, boolean head, Profile profile) {
        super(block, head, profile);
    }

    public static NetherVineBehavior from(ImmutableBlockState state) {
        return lookup(state, NetherVineBehavior.class);
    }
}
