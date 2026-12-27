package com.dirges.kaleidoscope.grilling.oil;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import net.kaleidoscope.lib.api.client.OilSection;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.kaleidoscope.lib.api.client.ClientPayload;
import net.kaleidoscope.lib.api.client.ClientPayloads;
import net.kaleidoscope.lib.api.event.ClientTickEvent;
import net.momirealms.craftengine.core.world.BlockPos;
import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerUnregisterChannelEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongPredicate;

/** Only the owning region reads CE state. Other regions consume immutable wire snapshots. */
public final class OilViewSync implements Listener, AutoCloseable {
    private record Key(int x, int y, int z) {
        long chunk() { return chunkKey(x, z); }
        ClientPayload packet(Map<Integer, Byte> cells) {
            return new ClientPayload(OilSection.CHANNEL, OilSection.encode(x, y, z, cells));
        }
    }

    static final class Section {
        private final Map<Integer, Object> owners = new HashMap<>();
        private final Map<Integer, Byte> cells = new HashMap<>();
        private volatile Snapshot cached;

        synchronized boolean update(int index, Object owner, byte code) {
            // A replaced controller may be removed after its successor has loaded.
            if (code == 0) {
                if (owners.remove(index, owner)) {
                    cells.remove(index);
                    cached = null;
                }
            } else {
                owners.put(index, owner);
                if (!Objects.equals(cells.put(index, code), code)) cached = null;
            }
            return !cells.isEmpty();
        }

        Snapshot snapshot(Key key) {
            Snapshot snapshot = cached;
            if (snapshot != null) return snapshot;
            synchronized (this) {
                if (cached == null) cached = new Snapshot(key.packet(cells), 12 + cells.size() * 3);
                return cached;
            }
        }
    }

    private static long chunkKey(int x, int z) {
        return (x & 0xffffffffL) | ((long) z << 32);
    }

    private record Snapshot(ClientPayload payload, int size) {}
    private record Sent(ClientPayload packet, int time) {}

    private static final class Column {
        final Map<Key, Section> sections = new ConcurrentHashMap<>();
        volatile boolean published;
    }

    static final class Field {
        private final Map<Long, Column> columns = new ConcurrentHashMap<>();
        private final AtomicLong additions = new AtomicLong();

        void update(int x, int y, int z, Object owner, byte code) {
            var key = new Key(x >> 4, y >> 4, z >> 4);
            int index = OilSection.index(x, y, z);
            var column = columns.compute(key.chunk(), (chunk, current) -> {
                if (current == null) {
                    if (code == 0) return null;
                    current = new Column();
                }
                Section section = current.sections.get(key);
                if (section == null) {
                    if (code == 0) return current;
                    section = new Section();
                    section.update(index, owner, code);
                    current.sections.put(key, section);
                } else if (!section.update(index, owner, code)) {
                    current.sections.remove(key);
                }
                return current.sections.isEmpty() ? null : current;
            });
            // Notify viewers only after the new column is visible in the map. Flow within
            // a column changes snapshots, not the set of chunks each player must check.
            if (column != null && !column.published) {
                column.published = true;
                additions.incrementAndGet();
            }
        }
    }

    static final class Viewer {
        final Field field;
        // Chunk notifications only enqueue coordinates. Only the player thread touches visible.
        private final Set<Long> arrivals = ConcurrentHashMap.newKeySet();
        private final Map<Long, Map<Key, Sent>> visible = new HashMap<>();
        private long observed = -1;
        private int checked;

        Viewer(Field field) { this.field = field; }

        void loaded(int x, int z) {
            long chunk = chunkKey(x, z);
            if (field.columns.containsKey(chunk)) arrivals.add(chunk);
        }

        void sync(int now, boolean ready, LongPredicate sent, Consumer<ClientPayload> send) {
            long version = field.additions.get();
            // Periodically reconcile missed chunk notifications without polling every oil
            // section on every player tick. Re-check visibility before sending any payload.
            if (ready && (observed != version || now < checked || now - checked >= 120)) {
                for (Long chunk : field.columns.keySet()) {
                    if (!visible.containsKey(chunk) && sent.test(chunk)) visible.put(chunk, new HashMap<>());
                }
                checked = now;
                observed = version;
            }
            for (Long chunk : arrivals) {
                if (arrivals.remove(chunk) && ready && sent.test(chunk)) {
                    // Loading a chunk again also resets its client-side mesh cache.
                    visible.put(chunk, new HashMap<>());
                }
            }
            int budget = 64 * 1024;
            var it = visible.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                if (!sent.test(entry.getKey())) { it.remove(); continue; }
                var previous = entry.getValue();
                var column = ready ? field.columns.get(entry.getKey()) : null;
                var keys = previous.keySet().iterator();
                while (keys.hasNext()) {
                    Key key = keys.next();
                    if (column == null || !column.sections.containsKey(key)) {
                        send.accept(key.packet(Map.of()));
                        keys.remove();
                    }
                }
                if (column == null) { it.remove(); continue; }
                if (budget <= 0) continue;
                for (var section : column.sections.entrySet()) {
                    Key key = section.getKey();
                    Snapshot snapshot = section.getValue().snapshot(key);
                    Sent last = previous.get(key);
                    if (last != null && last.packet == snapshot.payload && now >= last.time && now - last.time < 120) continue;
                    send.accept(snapshot.payload);
                    previous.put(key, new Sent(snapshot.payload, now));
                    if ((budget -= snapshot.size) <= 0) break;
                }
            }
            if (!ready) observed = -1;
        }
    }

    private final Map<UUID, Field> worlds = new ConcurrentHashMap<>();
    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private final KaleidoscopeGrillingPlugin plugin;
    private volatile boolean closed;

    public OilViewSync(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; }

    public void update(UUID world, BlockPos pos, Object owner, byte code) {
        if (closed) return;
        var field = code == 0 ? worlds.get(world) : worlds.computeIfAbsent(world, ignored -> new Field());
        if (field == null) return;
        field.update(pos.x(), pos.y(), pos.z(), owner, code);
        if (closed) worlds.remove(world, field);
    }

    @EventHandler public void chunkLoaded(PlayerChunkLoadEvent event) {
        if (viewers.isEmpty()) return;
        var viewer = viewers.get(event.getPlayer().getUniqueId());
        if (viewer != null && viewer.field == worlds.get(event.getWorld().getUID())) {
            viewer.loaded(event.getChunk().getX(), event.getChunk().getZ());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unloaded(WorldUnloadEvent event) {
        Field field = worlds.remove(event.getWorld().getUID());
        if (field != null) viewers.values().removeIf(viewer -> viewer.field == field);
    }

    @EventHandler public void tick(ClientTickEvent event) {
        if (closed || worlds.isEmpty() || !plugin.isEnabled()) return;
        var player = event.getPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player)) return;
        var field = worlds.get(player.getWorld().getUID());
        if (field == null) return;
        UUID id = player.getUniqueId();
        var viewer = viewers.get(id);
        if (viewer == null || viewer.field != field) {
            if (field.columns.isEmpty() || !plugin.worldOilsReady()
                    || !ClientProtocol.supports(player.getListeningPluginChannels(), OilSection.CHANNEL)) return;
            viewer = new Viewer(field);
            viewers.put(id, viewer);
        }
        boolean ready = plugin.worldOilsReady();
        viewer.sync(player.getTicksLived(), ready, player::isChunkSent, packet -> ClientPayloads.send(plugin, player, packet));
        if (closed || !ready || (viewer.visible.isEmpty() && field.columns.isEmpty())) viewers.remove(id, viewer);
    }

    @EventHandler public void quit(PlayerQuitEvent e) { viewers.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void world(PlayerChangedWorldEvent e) { viewers.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void respawn(PlayerRespawnEvent e) { viewers.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void unregister(PlayerUnregisterChannelEvent e) {
        if (ClientProtocol.FULL.equals(e.getChannel())) viewers.remove(e.getPlayer().getUniqueId());
    }
    @Override public void close() {
        closed = true;
        worlds.clear();
        viewers.clear();
    }
}
