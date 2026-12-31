package com.dirges.kaleidoscope.runtime.plugin;

import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.scheduler.TaskHandle;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.lang.reflect.InvocationTargetException;

/** Reload after every module in the transaction has registered its parsers. */
public final class ContentReload {
    private static TaskHandle pending;
    private ContentReload() { }

    // CE 26.12.3 replaced the executor overload with ReloadOptions in the same release series.
    @SuppressWarnings("unchecked")
    private static CompletableFuture<CraftEngine.ReloadResult> reload(CraftEngine engine, Executor async, Executor sync) {
        try {
            Object future;
            try {
                var legacy = CraftEngine.class.getMethod("reloadPlugin", Executor.class, Executor.class,
                        boolean.class, boolean.class);
                future = legacy.invoke(engine, async, sync, true, true);
            } catch (NoSuchMethodException modern) {
                var options = Class.forName("net.momirealms.craftengine.core.plugin.ReloadOptions",
                        false, CraftEngine.class.getClassLoader());
                var factory = options.getMethod("builder");
                var type = factory.getReturnType();
                var builder = factory.invoke(null);
                type.getMethod("asyncExecutor", Executor.class).invoke(builder, async);
                type.getMethod("syncExecutor", Executor.class).invoke(builder, sync);
                type.getMethod("reloadRecipe", boolean.class).invoke(builder, true);
                type.getMethod("callEvent", boolean.class).invoke(builder, true);
                future = CraftEngine.class.getMethod("reloadPlugin", options).invoke(engine, type.getMethod("build").invoke(builder));
            }
            return (CompletableFuture<CraftEngine.ReloadResult>) future;
        } catch (InvocationTargetException error) {
            return CompletableFuture.failedFuture(error.getCause());
        } catch (ReflectiveOperationException error) {
            return CompletableFuture.failedFuture(error);
        }
    }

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
            reload(ce, task -> context.scheduler().async(task), task -> context.scheduler().global(task))
                    .whenComplete((result, failure) -> {
                        if (failure != null || !result.success()) context.logger().log(java.util.logging.Level.SEVERE,
                                "Content reload failed; inspect CraftEngine configuration and run /ce reload all.", failure);
                    });
        }));
        pending=handle.get();
    }
}
