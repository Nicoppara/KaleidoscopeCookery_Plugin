package com.dirges.kaleidoscope.runtime.block;

import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;

/** Rebuilds geometry while preserving CE's fluid and random-tick state. Call during registry preparation. */
public final class ShapeStateCache {
    private ShapeStateCache() { }
    public static void rebuildGeometry(Object state) {
        var proxy=BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE;
        Object fluid=proxy.getFluidState(state);
        boolean randomTicks=proxy.isRandomlyTicking(state);
        try { proxy.initCache(state); }
        finally { proxy.setFluidState(state,fluid);proxy.setIsRandomlyTicking(state,randomTicks); }
    }
}
