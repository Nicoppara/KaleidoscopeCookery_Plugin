package com.dirges.kaleidoscope.runtime.block;

import java.util.*;
import java.util.concurrent.Executor;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.scheduler.TaskHandle;
import net.momirealms.craftengine.core.world.CEWorld;
import java.util.function.LongFunction;

/** One sparse readiness poll per module; callbacks always return to their owning region. */
public final class ChunkReadiness {
    private static final Map<ModulePlugin, Hub> HUBS = new IdentityHashMap<>();
    private ChunkReadiness() { }
    public static Owner owner(ModulePlugin plugin, CEWorld world, Executor dispatch) {
        return owner(plugin, world, key -> {
            var chunk = world.getChunkAtIfLoaded(key);
            return chunk != null && chunk.isActivated() ? chunk : null;
        }, dispatch);
    }
    static Owner owner(ModulePlugin plugin, Object identity, LongFunction<Object> chunks, Executor dispatch) {
        synchronized (HUBS) {
            Hub hub = HUBS.get(plugin);
            if (hub == null) {
                hub = new Hub(plugin); HUBS.put(plugin, hub);
                try { plugin.context().own(hub); }
                catch (RuntimeException | Error failure) { hub.close(); throw failure; }
            }
            return new Owner(hub, identity, chunks, dispatch);
        }
    }
    public static boolean ready(CEWorld world, long[] chunks) {
        for (long key : chunks) {
            var chunk = world.getChunkAtIfLoaded(key);
            if (chunk == null || !chunk.isActivated()) return false;
        }
        return true;
    }
    public static final class Owner {
        private final Hub hub;
        private final Object identity;
        private final LongFunction<Object> chunks;
        private final Executor dispatch;
        private final Set<Subscription> subscriptions = new HashSet<>();
        private boolean cancelled;
        private Owner(Hub hub, Object identity, LongFunction<Object> chunks, Executor dispatch) { this.hub = hub; this.identity = identity; this.chunks = chunks; this.dispatch = dispatch; }
        public void subscribe(long key, Runnable action) { add(key, action, false); }
        /** Runs for each observed activation, including subsequent unload/reload cycles. */
        public void subscribeEachLoad(long key, Runnable action) { add(key, action, true); }
        private void add(long key, Runnable action, boolean persistent) {
            synchronized (hub) {
                if (cancelled || hub.closed) return;
                var watch = hub.watches.computeIfAbsent(new Key(identity, key), value -> new Watch(value, chunks));
                var subscription = new Subscription(this, watch, Objects.requireNonNull(action), persistent);
                subscriptions.add(subscription); watch.subscriptions.add(subscription); hub.start();
            }
        }
        public void cancelAll() {
            synchronized (hub) {
                cancelled = true;
                for (var subscription : List.copyOf(subscriptions)) hub.remove(subscription);
                hub.stopIfIdle();
            }
        }
    }
    private record Key(Object identity, long chunk) { }
    private static final class Watch {
        final Key key;
        final Set<Subscription> subscriptions = new HashSet<>();
        Object activeChunk;
        final LongFunction<Object> chunks;
        long generation;
        Watch(Key key, LongFunction<Object> chunks) { this.key = key; this.chunks = chunks; }
    }
    private static final class Subscription {
        final Owner owner;
        final Watch watch;
        final Runnable action;
        final boolean persistent;
        long delivered = -1;
        boolean queued;
        Subscription(Owner owner, Watch watch, Runnable action, boolean persistent) { this.owner = owner; this.watch = watch; this.action = action; this.persistent = persistent; }
    }
    private static final class Hub implements AutoCloseable {
        final ModulePlugin plugin;
        final Map<Key, Watch> watches = new HashMap<>();
        TaskHandle task;
        boolean closed;
        Hub(ModulePlugin plugin) { this.plugin = plugin; }
        void start() { if (task == null) task = plugin.context().scheduler().globalRepeating(1, 10, this::poll); }
        void stopIfIdle() { if (watches.isEmpty() && task != null) { task.cancel(); task = null; } }
        void remove(Subscription subscription) {
            subscription.owner.subscriptions.remove(subscription);
            var watch = subscription.watch;
            watch.subscriptions.remove(subscription);
            if (watch.subscriptions.isEmpty()) watches.remove(watch.key, watch);
        }
        void poll() {
            var work = new ArrayList<Runnable>();
            synchronized (this) {
                if (closed) return;
                for (var watch : watches.values()) {
                    var chunk = watch.chunks.apply(watch.key.chunk);
                    if (chunk == null) { watch.activeChunk = null; continue; }
                    if (chunk != watch.activeChunk) { watch.activeChunk = chunk; watch.generation++; }
                    long generation = watch.generation;
                    for (var subscription : watch.subscriptions) {
                        if (subscription.queued || subscription.delivered == generation) continue;
                        subscription.queued = true; work.add(() -> dispatch(subscription, generation));
                    }
                }
            }
            work.forEach(Runnable::run);
        }
        void dispatch(Subscription subscription, long generation) {
            try {
                subscription.owner.dispatch.execute(() -> {
                    try {
                        synchronized (this) {
                            if (closed || subscription.owner.cancelled || !subscription.owner.subscriptions.contains(subscription)) return;
                            var watch = subscription.watch;
                            var current = watch.chunks.apply(watch.key.chunk);
                            if (current == null || current != watch.activeChunk || generation != watch.generation) return;
                            subscription.delivered = generation;
                        }
                        subscription.action.run();
                    } finally {
                        synchronized (this) {
                            subscription.queued = false;
                            if (!subscription.persistent && subscription.delivered == generation) remove(subscription);
                            stopIfIdle();
                        }
                    }
                });
            } catch (RuntimeException failure) {
                subscription.owner.cancelAll();
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Chunk readiness dispatch failed", failure);
            }
        }
        public void close() {
            synchronized (this) {
                if (closed) return;
                closed = true;
                for (var watch : List.copyOf(watches.values()))
                    for (var subscription : List.copyOf(watch.subscriptions)) remove(subscription);
                stopIfIdle();
            }
            synchronized (HUBS) { HUBS.remove(plugin, this); }
        }
    }
}
