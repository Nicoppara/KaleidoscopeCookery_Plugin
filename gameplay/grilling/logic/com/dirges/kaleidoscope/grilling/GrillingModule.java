package com.dirges.kaleidoscope.grilling;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.grilling.generation.NativePepperTypes;
import com.dirges.kaleidoscope.runtime.plugin.ContentModule;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.ModuleRegistrar;

public final class GrillingModule extends ContentModule<KaleidoscopeGrillingPlugin> {
    public GrillingModule() { super("Grilling"); }

    @Override protected KaleidoscopeGrillingPlugin create(ModuleContext context) {
        return new KaleidoscopeGrillingPlugin(context);
    }

    @Override public void declare(ModuleRegistrar registrar) {
        registrar.damageType(new DamageTypeDefinition("kaleidoscope_grilling:ordinary_skewer", "kaleidoscope_grilling.ordinary_skewer", 0,
                DamageTypeDefinition.Scaling.WHEN_CAUSED_BY_LIVING_NON_PLAYER));
    }

    @Override protected void beforeRegistration(ModuleContext context, KaleidoscopeGrillingPlugin gameplay) {
        NativePepperTypes.register(context);
        gameplay.prepareNativeContent();
    }
}
