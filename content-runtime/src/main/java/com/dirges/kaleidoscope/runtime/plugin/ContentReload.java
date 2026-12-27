package com.dirges.kaleidoscope.runtime.plugin;

import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.scheduler.TaskHandle;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import java.util.concurrent.atomic.AtomicReference;

/** Reload after every module in the transaction has registered its parsers. */
public final class ContentReload {
    private static TaskHandle pending;
    private ContentReload() { }
    public static synchronized void request(ModuleContext context) {
        // Startup modules now register before CE's first content pass; that pass already includes them.
        if(CraftEngine.instance().isEnabling())return;
        if(pending!=null&&!pending.cancelled())return;
        AtomicReference<TaskHandle> handle = new AtomicReference<>();
        handle.set(context.scheduler().globalRepeating(1, 10, () -> {
            var ce = CraftEngine.instance();
            if (ce.isEnabling() || ce.isReloading()) return;
            handle.get().cancel();
            synchronized(ContentReload.class){pending=null;}
            ce.reloadPlugin(task -> context.scheduler().async(task), task -> context.scheduler().global(task), true, true)
                    .whenComplete((result, failure) -> {
                        if (failure != null || !result.success()) context.logger().severe("Content reload failed; inspect CraftEngine configuration and run /ce reload all.");
                    });
        }));
        pending=handle.get();
    }
}
