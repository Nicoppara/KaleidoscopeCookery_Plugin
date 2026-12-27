package net.kaleidoscope.lib.ce;

import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;

final class ContentReadiness {
    private ContentReadiness() { }
    static boolean ready() {
        var engine = CraftEngine.instance();
        return engine != null && !engine.isReloading() && !CraftEngineItems.loadedItems().isEmpty();
    }
}
