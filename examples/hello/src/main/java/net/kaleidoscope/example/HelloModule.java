package net.kaleidoscope.example;

import java.util.List;
import net.kaleidoscope.lib.api.*;

public final class HelloModule implements KaleidoscopeModule {
    @Override public void onEnable(ModuleContext context) {
        context.registerCommand("khello", List.of(), "kaleidoscope.admin", (sender, command, label, args) -> {
            sender.sendMessage("Hello from " + context.id() + "; Folia=" + context.scheduler().folia()
                    + "; CraftEngine=" + context.craftEngine().version());
            return true;
        }, null);
        context.scheduler().global(() -> context.logger().info("Hello module activated; staged task executed after commit."));
    }
}
