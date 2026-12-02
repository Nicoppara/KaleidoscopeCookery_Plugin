package net.kaleidoscope.cookery.world;

import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;

public final class BlockSupport {
    private BlockSupport() {}

    public static boolean hasSturdyTop(Object level, Object pos, Object state) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(state, level, pos,
                DirectionProxy.UP, SupportTypeProxy.FULL);
    }
}
