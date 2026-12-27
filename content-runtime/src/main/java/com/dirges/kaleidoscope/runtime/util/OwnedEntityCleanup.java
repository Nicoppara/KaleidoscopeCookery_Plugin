package com.dirges.kaleidoscope.runtime.util;

import java.util.logging.Logger;
import net.kaleidoscope.lib.api.internal.EntityRollbackService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;

/** Compatibility facade; Lib owns all failed-output tombstones and recovery listeners. */
public final class OwnedEntityCleanup {
    private OwnedEntityCleanup() { }
    public static void install(org.bukkit.plugin.Plugin plugin) {
        if(plugin instanceof net.kaleidoscope.lib.api.runtime.ModulePlugin module)module.context().inventories();
    }
    public static boolean discard(Entity entity,Logger logger) {
        var service=Bukkit.getServicesManager().load(EntityRollbackService.class);
        if(service==null)throw new IllegalStateException("Lib output recovery is unavailable");
        return service.discard(entity);
    }
}
