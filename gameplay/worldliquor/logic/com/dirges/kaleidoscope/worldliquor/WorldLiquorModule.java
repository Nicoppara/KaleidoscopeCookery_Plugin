package com.dirges.kaleidoscope.worldliquor;

import com.dirges.kaleidoscope.runtime.plugin.ContentModule;
import com.dirges.kaleidoscope.worldliquor.bootstrap.KaleidoscopeWorldLiquorPlugin;
import net.kaleidoscope.lib.api.ModuleContext;

public final class WorldLiquorModule extends ContentModule<KaleidoscopeWorldLiquorPlugin> {
    public WorldLiquorModule() { super("WorldLiquor"); }

    @Override protected KaleidoscopeWorldLiquorPlugin create(ModuleContext context) {
        return new KaleidoscopeWorldLiquorPlugin(context);
    }
}
