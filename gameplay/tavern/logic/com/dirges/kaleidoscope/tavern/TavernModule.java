package com.dirges.kaleidoscope.tavern;

import com.dirges.kaleidoscope.runtime.plugin.ContentModule;
import com.dirges.kaleidoscope.tavern.platform.GrapeCarrierCompatibility;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import java.io.IOException;
import java.nio.file.Path;
import net.kaleidoscope.lib.api.ModuleContext;
import org.bukkit.Material;

public final class TavernModule extends ContentModule<KaleidoscopeTavernPlugin> {
    public TavernModule() { super("Tavern"); }

    @Override protected KaleidoscopeTavernPlugin create(ModuleContext context) {
        return new KaleidoscopeTavernPlugin(context);
    }

    @Override protected void preparePack(Path root) throws IOException {
        GrapeCarrierCompatibility.prepare(root, Material.getMaterial("PALE_HANGING_MOSS") != null);
    }
}
