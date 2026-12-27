package com.dirges.kaleidoscope.runtime.scheduler;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;

/**
 * Shared Paper 1.21.2+ ClientTickEndEvent / 1.21.1 entity-scheduler player tick multiplexer.
 * All per-tick player subsystems share one listener/fallback task per plugin.
 */
public final class ClientTickDispatcher {
    private static final Map<Plugin, Hub> HUBS = new ConcurrentHashMap<>();

    private record Subscriber(BooleanSupplier hasWork, Consumer<Player> onTick, Consumer<Player> onQuit,
                              AtomicBoolean failed) { }

    private ClientTickDispatcher() { }

    public static void unregisterAll(Plugin plugin) {
        synchronized (HUBS) {
            Hub hub = HUBS.remove(plugin);
            if (hub != null) hub.close();
        }
    }

    public static AutoCloseable register(Plugin plugin, BooleanSupplier hasWork, Consumer<Player> onTick) {
        return register(plugin, hasWork, onTick, null);
    }

    public static AutoCloseable register(
            Plugin plugin,
            BooleanSupplier hasWork,
            Consumer<Player> onTick,
            Consumer<Player> onQuit
    ) {
        Subscriber subscriber = new Subscriber(hasWork, onTick, onQuit, new AtomicBoolean());
        Hub hub;
        synchronized (HUBS) {
            if (!plugin.isEnabled()) return () -> { };
            hub = HUBS.computeIfAbsent(plugin, Hub::new);
            hub.subscribers.add(subscriber);
        }
        return () -> {
            synchronized (HUBS) {
                hub.subscribers.remove(subscriber);
                if (hub.subscribers.isEmpty() && HUBS.remove(plugin, hub)) {
                    hub.close();
                }
            }
        };
    }

    private static final class Hub implements Listener, AutoCloseable {
        private final Plugin plugin;
        private final CopyOnWriteArrayList<Subscriber> subscribers = new CopyOnWriteArrayList<>();

        private static final class Ticker {
            final Player player;
            volatile ScheduledTask task;

            Ticker(Player player) {
                this.player = player;
            }

            void cancel() {
                ScheduledTask scheduled = this.task;
                if (scheduled != null) scheduled.cancel();
            }
        }

        private final Map<UUID, Ticker> fallbackTasks = new ConcurrentHashMap<>();
        private final boolean nativeClientTick;
        private volatile boolean closed;

        Hub(Plugin plugin) {
            this.plugin = plugin;
            try {
                this.nativeClientTick = registerClientTickHook();
                net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
                if (!this.nativeClientTick) {
                    for (Player player : Bukkit.getOnlinePlayers()) startFallbackTicker(player, false);
                }
            } catch (RuntimeException | LinkageError error) {
                close();
                throw error;
            }
        }

        private void dispatch(Player player, boolean quitting) {
            for (Subscriber subscriber : subscribers) {
                if (closed || !plugin.isEnabled()) return;
                try {
                    Consumer<Player> callback = quitting ? subscriber.onQuit : subscriber.onTick;
                    if (callback == null || (!quitting && !subscriber.hasWork.getAsBoolean())) continue;
                    // A preceding subscriber can close the hub or start an asynchronous teleport.
                    if (closed || !Bukkit.isOwnedByCurrentRegion(player)) return;
                    callback.accept(player);
                } catch (RuntimeException | LinkageError error) {
                    if (subscriber.failed.compareAndSet(false, true)) {
                        plugin.getLogger().log(Level.SEVERE, "Client tick subscriber failed (reported once)", error);
                    }
                }
            }
        }

        @SuppressWarnings("unchecked")
        private boolean registerClientTickHook() {
            try {
                Class<? extends Event> eventClass = (Class<? extends Event>)
                        Class.forName("io.papermc.paper.event.packet.ClientTickEndEvent");
                MethodHandle getPlayer = MethodHandles.publicLookup()
                        .unreflect(eventClass.getMethod("getPlayer"))
                        .asType(MethodType.methodType(Player.class, Event.class));
                Bukkit.getPluginManager().registerEvent(eventClass, this, EventPriority.MONITOR, (listener, event) -> {
                    if (this.closed || !eventClass.isInstance(event)) {
                        return;
                    }
                    try {
                        Player player = (Player) getPlayer.invokeExact(event);
                        if (player != null) {
                            dispatch(player, false);
                        }
                    } catch (Throwable error) {
                        if (error instanceof Error fatal) {
                            throw fatal;
                        }
                        throw new IllegalStateException("Cannot dispatch ClientTickEndEvent", error);
                    }
                }, this.plugin, false);
                return true;
            } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException legacyPaper1211) {
                return false;
            }
        }

        private void startFallbackTicker(Player player, boolean joining) {
            if (this.closed || this.nativeClientTick) return;
            UUID id = player.getUniqueId();
            Ticker ticker = new Ticker(player);
            // Install before scheduling: retirement may race the return of runAtFixedRate.
            // An old online-player snapshot must never replace a newer join.
            if (joining) {
                Ticker previous = this.fallbackTasks.put(id, ticker);
                if (previous != null) previous.cancel();
            } else if (this.fallbackTasks.putIfAbsent(id, ticker) != null) {
                return;
            }
            try {
                if (this.closed) return;
                ticker.task = SafeScheduler.runEntityAtFixedRate(this.plugin, player, scheduled -> {
                    if (this.closed || this.fallbackTasks.get(id) != ticker || !player.isOnline()) {
                        this.fallbackTasks.remove(id, ticker);
                        scheduled.cancel();
                        return;
                    }
                    dispatch(player, false);
                }, () -> this.fallbackTasks.remove(id, ticker), 1L, 1L);
            } finally {
                if (ticker.task == null || this.closed || this.fallbackTasks.get(id) != ticker) {
                    this.fallbackTasks.remove(id, ticker);
                    ticker.cancel();
                }
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onJoin(PlayerJoinEvent event) {
            if (!this.nativeClientTick) {
                startFallbackTicker(event.getPlayer(), true);
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onQuit(PlayerQuitEvent event) {
            Player player = event.getPlayer();
            UUID id = player.getUniqueId();
            Ticker ticker = this.fallbackTasks.get(id);
            if (ticker != null && ticker.player != player) return;
            if (ticker != null && this.fallbackTasks.remove(id, ticker)) ticker.cancel();
            dispatch(player, true);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDisable(PluginDisableEvent event) {
            if (event.getPlugin() == this.plugin) unregisterAll(this.plugin);
        }

        @Override
        public void close() {
            this.closed = true;
            this.subscribers.clear();
            HandlerList.unregisterAll(this);
            for (Ticker task : this.fallbackTasks.values()) {
                task.cancel();
            }
            this.fallbackTasks.clear();
        }
    }
}
