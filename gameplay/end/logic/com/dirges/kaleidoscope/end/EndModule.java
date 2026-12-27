package com.dirges.kaleidoscope.end;

import com.dirges.kaleidoscope.end.bootstrap.KaleidoscopeEndPlugin;
import com.dirges.kaleidoscope.runtime.plugin.ContentModule;
import net.kaleidoscope.lib.api.ModuleContext;

public final class EndModule extends ContentModule<KaleidoscopeEndPlugin> {
    public EndModule() { super("End"); }

    @Override protected KaleidoscopeEndPlugin create(ModuleContext context) {
        return new KaleidoscopeEndPlugin(context);
    }
}
