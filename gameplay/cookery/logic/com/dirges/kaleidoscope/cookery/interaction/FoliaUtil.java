package com.dirges.kaleidoscope.cookery.interaction;

import org.bukkit.Location;
import org.bukkit.entity.Entity;

import net.kaleidoscope.lib.api.scheduler.TaskHandle;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import net.momirealms.craftengine.core.world.World;

public final class FoliaUtil {
    private static final boolean FOLIA = net.kaleidoscope.lib.api.runtime.ServerPlatform.folia();
    // Lib 跟踪并取消模块任务；此门同时保护当前线程直接执行的兼容入口。
    private static volatile boolean disabled;

    private FoliaUtil() {}

    public static boolean isFolia() {
        return FOLIA;
    }

    public static void shutdown() {
        disabled = true;
    }

    private static net.kaleidoscope.lib.api.scheduler.ModuleScheduler scheduler() {
        return KaleidoscopeCookeryPlugin.instance().context().scheduler();
    }

    private static Runnable guarded(Runnable task) {
        return () -> {
            if (!disabled) {
                task.run();
            }
        };
    }

    // 以下封装均进入 Lib 的模块调度器。
    // 与 runEntity 不同，这些任务在 Paper 上同样入队以维持延迟语义
    public static void run(Runnable task, Location location) {
        scheduler().region(location.getWorld(), location.getBlockX() >> 4, location.getBlockZ() >> 4, guarded(task));
    }

    public static void run(Runnable task, World world, int chunkX, int chunkZ) {
        scheduler().region((org.bukkit.World) world.platformWorld(), chunkX, chunkZ, guarded(task));
    }

    public static void run(Runnable task, Runnable retired, Entity entity) {
        scheduler().entity(entity, guarded(task), retired);
    }

    public static TaskHandle runLater(Runnable task, long delay, Location location) {
        return scheduler().regionLater(location.getWorld(), location.getBlockX() >> 4, location.getBlockZ() >> 4, delay, guarded(task));
    }

    public static TaskHandle runLater(Runnable task, long delay, World world, int chunkX, int chunkZ) {
        return scheduler().regionLater((org.bukkit.World) world.platformWorld(), chunkX, chunkZ, delay, guarded(task));
    }

    public static TaskHandle runLater(Runnable task, Runnable retired, long delay, Entity entity) {
        return scheduler().entityLater(entity, delay, guarded(task), retired);
    }

    // 本区域直接跑 否则投递到实体所属 region 与上面几个直通封装不同 paper 上是同步执行
    public static void runEntity(Entity entity, Runnable task) {
        runEntity(entity, task, () -> {});
    }

    public static void runEntity(Entity entity, Runnable task, Runnable retired) {
        if (org.bukkit.Bukkit.isOwnedByCurrentRegion(entity)) guarded(task).run();
        else scheduler().entity(entity, guarded(task), retired);
    }

    public static void teleport(Entity entity, Location location) {
        teleportThen(entity, location, null);
    }

    // 依赖新位置的后续设置必须走 after folia 下 teleportAsync 是异步的
    // 写在调用点后面会在落地前就执行 after 跑在目标 region 线程 传送被拒则不执行
    public static void teleportThen(Entity entity, Location location, Runnable after) {
        KaleidoscopeCookeryPlugin.instance().context().entities().teleportThen(entity, location,
                after == null ? () -> {} : guarded(after))
                .exceptionally(error -> {
                    KaleidoscopeCookeryPlugin.instance().getLogger().log(java.util.logging.Level.WARNING, "Entity teleport failed", error);
                    return false;
                });
    }

}
