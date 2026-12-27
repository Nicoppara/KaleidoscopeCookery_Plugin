package com.dirges.kaleidoscope.runtime.compat;

import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;

/**
 * Version-safe bridge for CraftEventFactory.handleBlockGrowEvent across MC 1.21.1-26.3.
 */
public final class CropGrowthEvents {
    private CropGrowthEvents() { }

    public static boolean grow(Object level, Object pos, ImmutableBlockState next, int flags) {
        return handleBlockGrowEvent(level, pos, next.customBlockState().minecraftState(), flags);
    }

    public static boolean handleBlockGrowEvent(Object level, Object pos, Object state, int flags) {
        if (VersionHelper.isOrAbove1_21_5) {
            return CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(level, pos, state, flags);
        }
        return CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(level, pos, state);
    }
}
