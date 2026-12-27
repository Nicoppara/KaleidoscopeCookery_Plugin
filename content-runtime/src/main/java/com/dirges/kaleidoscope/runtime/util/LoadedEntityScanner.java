package com.dirges.kaleidoscope.runtime.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.runtime.*;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

/** Coalesces startup scans per owner. Only loaded chunks on their own region are visited. */
public final class LoadedEntityScanner {
    private static final Map<Plugin, Scan> STARTING = new HashMap<>();
    private static final int PER_TICK = 32, MAX_PENDING = 64;
    private LoadedEntityScanner() { }

    public static AutoCloseable scan(Plugin owner, Consumer<Entity> consumer) {
        return register(owner, new Request(null, Objects.requireNonNull(consumer), null));
    }

    /** A null environment selects all worlds. Chunk visitors do not require entities to be loaded. */
    public static AutoCloseable scanChunks(Plugin owner, World.Environment environment, Consumer<Chunk> consumer) {
        return register(owner, new Request(environment, null, Objects.requireNonNull(consumer)));
    }

    private static Request register(Plugin owner, Request request) {
        Objects.requireNonNull(owner);
        Scan scan;
        boolean create;
        synchronized (STARTING) {
            create = !STARTING.containsKey(owner);
            scan = STARTING.computeIfAbsent(owner, Scan::new);
            request.scan = scan;
            scan.requests.add(request);
        }
        try {
            if (owner instanceof ModulePlugin module) module.context().own(request);
            if (create) {
                scan.clock = ModuleTasks.global().runAtFixedRate(owner, task -> scan.tick(), 1, 1);
                if (scan.closed.get()) scan.clock.cancel();
            }
        } catch (RuntimeException | Error failure) {
            if (create) scan.close();
            else request.close();
            throw failure;
        }
        return request;
    }

    private record ChunkRef(World world, int x, int z) { }

    private static final class Request implements AutoCloseable {
        final World.Environment environment;
        volatile Consumer<Entity> entityVisitor;
        volatile Consumer<Chunk> chunkVisitor;
        volatile Scan scan;

        Request(World.Environment environment, Consumer<Entity> entityVisitor, Consumer<Chunk> chunkVisitor) {
            this.environment = environment;
            this.entityVisitor = entityVisitor;
            this.chunkVisitor = chunkVisitor;
        }

        boolean matches(World world) {
            return environment == null || environment == world.getEnvironment();
        }

        void clear() {
            entityVisitor = null;
            chunkVisitor = null;
            scan = null;
        }

        @Override public void close() {
            Scan current;
            synchronized (STARTING) {
                current = scan;
                if (current == null) return;
                clear();
                current.requests.remove(this);
                if (!current.requests.isEmpty()) return;
                STARTING.remove(current.owner, current);
            }
            // Don't call into the scheduler while holding the registration lock.
            current.close();
        }
    }

    // Register before submitting. A region can finish before its scheduler returns the handle.
    private static final class Pending {
        volatile ScheduledTask task;
    }

    private static final class Scan implements AutoCloseable {
        final Plugin owner;
        final List<Request> requests = new CopyOnWriteArrayList<>();
        final Set<Pending> pending = ConcurrentHashMap.newKeySet();
        final AtomicBoolean closed = new AtomicBoolean();
        volatile ScheduledTask clock;
        // Only the global ticker accesses this queue. Closing detaches the requests and cancels the ticker.
        final Deque<ChunkRef> chunks = new ArrayDeque<>();
        boolean started;

        Scan(Plugin owner) { this.owner = owner; }

        void tick() {
            if (closed.get() || !owner.isEnabled()) { close(); return; }
            try {
                if (!started) {
                    started = true;
                    synchronized (STARTING) { STARTING.remove(owner, this); }
                    for (World world : Bukkit.getWorlds()) {
                        if (closed.get()) return;
                        if (requests.stream().noneMatch(r -> r.matches(world))) continue;
                        for (Chunk chunk : world.getLoadedChunks()) {
                            chunks.addLast(new ChunkRef(world, chunk.getX(), chunk.getZ()));
                        }
                    }
                }
                // A cancelled task might never enter the callback.
                for (Pending entry : pending) {
                    var task = entry.task;
                    if (task != null && task.getExecutionState() == ScheduledTask.ExecutionState.CANCELLED)
                        pending.remove(entry);
                }
                for (int count = 0; count < PER_TICK && !closed.get() && pending.size() < MAX_PENDING; count++) {
                    ChunkRef ref = chunks.pollFirst();
                    if (ref == null) break;
                    var entry = new Pending();
                    pending.add(entry);
                    entry.task = ModuleTasks.region().run(owner, ref.world, ref.x, ref.z, scheduled -> {
                        try { visit(ref); }
                        finally { pending.remove(entry); }
                    });
                    if (entry.task == null) pending.remove(entry);
                    else if (closed.get()) entry.task.cancel();
                }
                if (chunks.isEmpty() && pending.isEmpty()) close();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void visit(ChunkRef ref) {
            if (closed.get() || !owner.isEnabled() || !Bukkit.isOwnedByCurrentRegion(ref.world, ref.x, ref.z)
                    || !ref.world.isChunkLoaded(ref.x, ref.z)) return;
            Chunk chunk = ref.world.getChunkAt(ref.x, ref.z);
            boolean needEntities = false;
            for (Request request : requests) {
                needEntities |= request.entityVisitor != null;
                var visitor = request.chunkVisitor;
                if (visitor == null || !request.matches(ref.world) || closed.get()) continue;
                try { visitor.accept(chunk); }
                catch (RuntimeException | LinkageError failure) { failed(request, failure); }
            }
            // getEntities() can synchronously load entity data. Later arrivals use the normal load events.
            if (!needEntities || closed.get() || !ref.world.isChunkLoaded(ref.x, ref.z) || !chunk.isEntitiesLoaded()) return;
            for (Entity entity : chunk.getEntities()) {
                if (closed.get()) return;
                if (!Bukkit.isOwnedByCurrentRegion(entity)) continue;
                for (Request request : requests) {
                    var visitor = request.entityVisitor;
                    if (visitor == null) continue;
                    try { visitor.accept(entity); }
                    catch (RuntimeException | LinkageError failure) { failed(request, failure); }
                }
            }
        }

        void failed(Request request, Throwable failure) {
            request.close();
            owner.getLogger().log(java.util.logging.Level.WARNING, "Loaded chunk scan callback failed", failure);
        }

        @Override public void close() {
            synchronized (STARTING) {
                if (!closed.compareAndSet(false, true)) return;
                STARTING.remove(owner, this);
                for (Request request : requests) request.clear();
                requests.clear();
            }
            if (clock != null) clock.cancel();
            for (Pending entry : pending) {
                var task = entry.task;
                if (task != null) task.cancel();
            }
            pending.clear();
        }
    }
}
