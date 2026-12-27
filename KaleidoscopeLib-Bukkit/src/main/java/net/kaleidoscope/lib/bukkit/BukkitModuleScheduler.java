package net.kaleidoscope.lib.bukkit;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kaleidoscope.lib.api.scheduler.*;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

/** Tasks requested while staging are only scheduled at activation, so one-shot work is not lost. */
public final class BukkitModuleScheduler implements ModuleScheduler, AutoCloseable {
    private final Plugin plugin;
    private final BooleanSupplier active;
    private final Set<Handle> handles = ConcurrentHashMap.newKeySet();
    private boolean started, closed;
    BukkitModuleScheduler(Plugin plugin, BooleanSupplier active) { this.plugin = plugin; this.active = active; }
    @Override public boolean folia() { return net.kaleidoscope.lib.api.runtime.ServerPlatform.folia(); }
    private static long ticks(long ticks) { if (ticks < 1) throw new IllegalArgumentException("Ticks must be >= 1"); return ticks; }
    private static long millis(Duration delay) {
        long millis = Objects.requireNonNull(delay).toMillis();
        if (millis < 1) throw new IllegalArgumentException("Duration must be at least 1 ms"); return millis;
    }
    private synchronized TaskHandle submit(boolean repeat, Runnable action, Function<Handle, ScheduledTask> factory) {
        if (closed) throw new IllegalStateException("Module scheduler is closed");
        Handle handle = new Handle(repeat, Objects.requireNonNull(action), factory); handles.add(handle);
        if (started) handle.start(); return handle;
    }
    synchronized void activate() {
        if (closed) throw new IllegalStateException("Module scheduler is closed");
        started = true;
        RuntimeException failure = null;
        for (Handle handle : Set.copyOf(handles)) try { handle.start(); }
        catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        if (failure != null) throw failure;
    }
    int pendingTasks() { return handles.size(); }
    @Override public TaskHandle global(Runnable action) { return globalLater(1, action); }
    @Override public TaskHandle globalLater(long delay, Runnable action) {
        ticks(delay); return submit(false, action, h -> plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, h::run, delay));
    }
    @Override public TaskHandle globalRepeating(long delay, long period, Runnable action) {
        ticks(delay); ticks(period); return submit(true, action, h -> plugin.getServer().getGlobalRegionScheduler().runAtFixedRate(plugin, h::run, delay, period));
    }
    @Override public TaskHandle region(World world, int x, int z, Runnable action) { return regionLater(world, x, z, 1, action); }
    @Override public TaskHandle regionLater(World world, int x, int z, long delay, Runnable action) {
        Objects.requireNonNull(world); ticks(delay);
        return submit(false, action, h -> plugin.getServer().getRegionScheduler().runDelayed(plugin, world, x, z, h::run, delay));
    }
    @Override public TaskHandle regionRepeating(World world, int x, int z, long delay, long period, Runnable action) {
        Objects.requireNonNull(world); ticks(delay); ticks(period);
        return submit(true, action, h -> plugin.getServer().getRegionScheduler().runAtFixedRate(plugin, world, x, z, h::run, delay, period));
    }
    @Override public TaskHandle entity(Entity entity, Runnable action, Runnable retired) { return entityLater(entity, 1, action, retired); }
    @Override public TaskHandle entityLater(Entity entity, long delay, Runnable action, Runnable retired) {
        Objects.requireNonNull(entity); ticks(delay);
        return submit(false, action, h -> {
            ScheduledTask task = entity.getScheduler().runDelayed(plugin, h::run, () -> h.retire(retired), delay);
            if (task == null) h.retire(retired);
            return task;
        });
    }
    @Override public TaskHandle entityRepeating(Entity entity, long delay, long period, Runnable action, Runnable retired) {
        Objects.requireNonNull(entity); ticks(delay); ticks(period);
        return submit(true, action, h -> {
            ScheduledTask task = entity.getScheduler().runAtFixedRate(plugin, h::run, () -> h.retire(retired), delay, period);
            if (task == null) h.retire(retired);
            return task;
        });
    }
    @Override public TaskHandle async(Runnable action) {
        return submit(false, action, h -> plugin.getServer().getAsyncScheduler().runNow(plugin, h::run));
    }
    @Override public TaskHandle asyncLater(Duration delay, Runnable action) {
        long ms = millis(delay); return submit(false, action, h -> plugin.getServer().getAsyncScheduler().runDelayed(plugin, h::run, ms, TimeUnit.MILLISECONDS));
    }
    @Override public TaskHandle asyncRepeating(Duration delay, Duration period, Runnable action) {
        long ms = millis(delay), interval = millis(period);
        return submit(true, action, h -> plugin.getServer().getAsyncScheduler().runAtFixedRate(plugin, h::run, ms, interval, TimeUnit.MILLISECONDS));
    }
    @Override public synchronized void close() { closed = true; for (Handle h : Set.copyOf(handles)) h.cancel(); }
    private final class Handle implements TaskHandle {
        private final boolean repeat;
        private final Runnable action;
        private final Function<Handle, ScheduledTask> factory;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile ScheduledTask task;
        private boolean submitted;
        Handle(boolean repeat, Runnable action, Function<Handle, ScheduledTask> factory) { this.repeat = repeat; this.action = action; this.factory = factory; }
        synchronized void start() {
            if (submitted || cancelled.get()) return; submitted = true;
            try { task = factory.apply(this); }
            catch (RuntimeException | Error failure) { cancel(); throw failure; }
            if (task == null) cancel(); else if (cancelled.get()) task.cancel();
        }
        void run(ScheduledTask ignored) {
            try { if (!cancelled.get() && active.getAsBoolean()) action.run(); }
            catch (RuntimeException | Error failure) { cancel(); throw failure; }
            finally { if (!repeat) { cancelled.set(true); handles.remove(this); } }
        }
        void retire(Runnable callback) {
            if (!cancelled.compareAndSet(false, true)) return;
            handles.remove(this);
            if (active.getAsBoolean() && callback != null) callback.run();
        }
        @Override public void cancel() { cancelled.set(true); ScheduledTask current = task; if (current != null) current.cancel(); handles.remove(this); }
        @Override public boolean cancelled() { return cancelled.get(); }
    }
}
