package com.dirges.kaleidoscope.end.gardening;

import com.dirges.kaleidoscope.runtime.block.FruitVineBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;

public final class DreamBerryBehavior extends FruitVineBehavior {
    public static final String HEAD = "kaleidoscope_end:dream_berry_head";
    public static final String BODY = "kaleidoscope_end:dream_berry_plant";
    public static final String FRUIT = "kaleidoscope_end:dream_berry";

    private static final Profile DREAM = new Profile(HEAD, BODY, FRUIT, Direction.DOWN, true);

    public DreamBerryBehavior(BlockDefinition block, boolean head) {
        super(block, head, DREAM);
    }

    public static DreamBerryBehavior from(ImmutableBlockState state) {
        return lookup(state, DreamBerryBehavior.class);
    }
}
