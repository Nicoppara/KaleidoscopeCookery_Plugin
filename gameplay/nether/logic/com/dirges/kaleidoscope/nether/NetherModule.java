package com.dirges.kaleidoscope.nether;

import com.dirges.kaleidoscope.nether.bootstrap.KaleidoscopeNetherPlugin;
import com.dirges.kaleidoscope.runtime.plugin.ContentModule;
import net.kaleidoscope.lib.api.ModuleContext;

public final class NetherModule extends ContentModule<KaleidoscopeNetherPlugin> {
    public NetherModule() { super("Nether"); }

    @Override protected KaleidoscopeNetherPlugin create(ModuleContext context) {
        return new KaleidoscopeNetherPlugin(context);
    }
}
