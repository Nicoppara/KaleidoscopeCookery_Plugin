package net.kaleidoscope.lib.api.scheduler;

import java.time.Duration;
import org.bukkit.World;
import org.bukkit.entity.Entity;

/** Tick delays are at least one tick. Async durations must be positive. All tasks belong to the module. */
public interface ModuleScheduler {
    boolean folia();
    TaskHandle global(Runnable action);
    TaskHandle globalLater(long ticks, Runnable action);
    TaskHandle globalRepeating(long initialTicks, long periodTicks, Runnable action);
    TaskHandle region(World world, int chunkX, int chunkZ, Runnable action);
    TaskHandle regionLater(World world, int chunkX, int chunkZ, long ticks, Runnable action);
    TaskHandle regionRepeating(World world, int chunkX, int chunkZ, long initialTicks, long periodTicks, Runnable action);
    TaskHandle entity(Entity entity, Runnable action, Runnable retired);
    TaskHandle entityLater(Entity entity, long ticks, Runnable action, Runnable retired);
    TaskHandle entityRepeating(Entity entity, long initialTicks, long periodTicks, Runnable action, Runnable retired);
    TaskHandle async(Runnable action);
    TaskHandle asyncLater(Duration delay, Runnable action);
    TaskHandle asyncRepeating(Duration initialDelay, Duration period, Runnable action);
}
