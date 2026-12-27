package net.kaleidoscope.example;

import net.kaleidoscope.lib.api.*;

/** Native transaction fixture. Does not apply damage or change any world blocks. */
public final class DamageModule implements KaleidoscopeModule {
    @Override public void declare(ModuleRegistrar registrar) {
        registrar.damageType(new DamageTypeDefinition("example_damage:heat", "inFire", 0.1f));
    }
    @Override public void onEnable(ModuleContext context) {
        context.logger().info("Prepared example_damage:heat; it becomes visible after native commit.");
    }
}
