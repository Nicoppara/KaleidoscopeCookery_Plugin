package net.kaleidoscope.client;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.kaleidoscope.lib.api.client.OilSection;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import java.util.*;

/** Owned by the client tick / extraction thread. No references to unloaded chunks. */
final class OilCache<M> {
    record Key(int x, int y, int z) {
        long packed() { return SectionPos.asLong(x, y, z); }
    }
    static final class Entry<M> {
        final Key key;
        final byte[] cells;
        final BitSet occupied = new BitSet(4096);
        final AABB bounds;
        long seen;
        M mesh;

        Entry(Key key, byte[] cells, long now) {
            this.key = key;
            this.cells = cells;
            seen = now;
            int x = key.x << 4, y = key.y << 4, z = key.z << 4;
            bounds = new AABB(x, y, z, x + 16, y + 16, z + 16);
        }

        boolean near(int x, int y, int z) {
            int lx = x - (key.x << 4), ly = y - (key.y << 4), lz = z - (key.z << 4);
            for (int dy = Math.max(0, ly - 1); dy <= Math.min(15, ly + 1); dy++)
                for (int dz = Math.max(0, lz - 1); dz <= Math.min(15, lz + 1); dz++)
                    for (int dx = Math.max(0, lx - 1); dx <= Math.min(15, lx + 1); dx++)
                        if (cells[OilSection.index(dx, dy, dz)] != 0) return true;
            return false;
        }
    }

    private final Long2ObjectLinkedOpenHashMap<Entry<M>> sections = new Long2ObjectLinkedOpenHashMap<>();
    // Chunk notifications are frequent while travelling. Index just the occupied sections by column.
    private final Long2ObjectOpenHashMap<List<Key>> columns = new Long2ObjectOpenHashMap<>();
    private long tick;

    private static long column(int x, int z) { return (x & 0xffffffffL) | ((long) z << 32); }

    private void unindex(Key key) {
        long id = column(key.x, key.z);
        var keys = columns.get(id);
        keys.remove(key);
        if (keys.isEmpty()) columns.remove(id);
    }

    Collection<Entry<M>> entries() { return sections.values(); }
    Entry<M> get(Key key) { return sections.get(key.packed()); }
    Entry<M> get(int x, int y, int z) { return sections.get(SectionPos.asLong(x, y, z)); }
    boolean empty() { return sections.isEmpty(); }
    void clear() { sections.clear(); columns.clear(); }
    int cell(int x, int y, int z) {
        Entry<M> entry = get(x >> 4, y >> 4, z >> 4);
        if (entry == null) return 0;
        return entry.cells[OilSection.index(x, y, z)];
    }

    void accept(OilSection packet) {
        Entry<M> old = get(packet.x(), packet.y(), packet.z());
        Key key = old == null ? new Key(packet.x(), packet.y(), packet.z()) : old.key;
        if (packet.cells().length == 0) {
            if (old == null) return;
            sections.remove(key.packed());
            unindex(key);
            invalidateEdges(key, old, null);
        } else if (old != null && Arrays.equals(old.cells, packet.cells())) {
            old.seen = tick;
        } else {
            if (old == null) columns.computeIfAbsent(column(key.x, key.z), id -> new ArrayList<>(1)).add(key);
            var next = new Entry<M>(key, packet.cells(), tick);
            for (int i = 0; i < next.cells.length; i++) {
                if (next.cells[i] != 0) next.occupied.set(i);
            }
            sections.put(key.packed(), next);
            invalidateEdges(key, old, next);
        }
    }

    // Only changes to a boundary cell can affect another section. Include removed
    // cells as well as new ones, and diagonals at shared edges and corners.
    private void invalidateEdges(Key key, Entry<M> old, Entry<M> next) {
        if (sections.size() <= (next == null ? 0 : 1)) return;
        int neighbours = 0;
        if (old != null) neighbours |= changedEdges(old, next);
        if (next != null) neighbours |= changedEdges(next, old);
        while (neighbours != 0) {
            int i = Integer.numberOfTrailingZeros(neighbours);
            neighbours &= neighbours - 1;
            var entry = get(key.x + i % 3 - 1, key.y + i / 9 - 1, key.z + i / 3 % 3 - 1);
            if (entry != null) entry.mesh = null;
        }
    }

    private static int changedEdges(Entry<?> source, Entry<?> other) {
        int mask = 0;
        for (int i = source.occupied.nextSetBit(0); i >= 0; i = source.occupied.nextSetBit(i + 1)) {
            if (other != null && source.cells[i] == other.cells[i]) continue;
            int x = i & 15, y = i >> 8, z = (i >> 4) & 15;
            if (x != 0 && x != 15 && y != 0 && y != 15 && z != 0 && z != 15) continue;
            for (int dy = y == 0 ? -1 : 0; dy <= (y == 15 ? 1 : 0); dy++)
                for (int dz = z == 0 ? -1 : 0; dz <= (z == 15 ? 1 : 0); dz++)
                    for (int dx = x == 0 ? -1 : 0; dx <= (x == 15 ? 1 : 0); dx++)
                        if (dx != 0 || dy != 0 || dz != 0) mask |= 1 << (13 + dy * 9 + dz * 3 + dx);
        }
        return mask;
    }

    void blockChanged(int x, int y, int z) {
        // Corner heights sample diagonals, and flow also samples above and below.
        if (empty()) return;
        for (int sx = (x - 1) >> 4; sx <= (x + 1) >> 4; sx++)
            for (int sy = (y - 1) >> 4; sy <= (y + 1) >> 4; sy++)
                for (int sz = (z - 1) >> 4; sz <= (z + 1) >> 4; sz++) {
                    var entry = get(sx, sy, sz);
                    if (entry != null && entry.mesh != null && entry.near(x, y, z)) entry.mesh = null;
                }
    }

    void lightChanged(int x, int y, int z) {
        // Vanilla takes the max light of the cell and the block above or below it.
        if (empty()) return;
        var here = get(x, y, z);
        var below = get(x, y - 1, z);
        var above = get(x, y + 1, z);
        if (here != null) here.mesh = null;
        if (below != null && below.occupied.nextSetBit(15 << 8) >= 0) below.mesh = null;
        if (above != null) {
            int first = above.occupied.nextSetBit(0);
            if (first >= 0 && first < 256) above.mesh = null;
        }
    }

    void chunk(int x, int z, boolean unloaded) {
        if (columns.isEmpty()) return;
        if (unloaded) {
            var removed = columns.remove(column(x, z));
            if (removed != null) for (var key : removed) sections.remove(key.packed());
        }
        for (int cx = x - 1; cx <= x + 1; cx++) {
            for (int cz = z - 1; cz <= z + 1; cz++) {
                var keys = columns.get(column(cx, cz));
                if (keys != null) for (var key : keys) get(key).mesh = null;
            }
        }
    }

    void advance() {
        if (++tick % 20 != 0) return;
        // Expire lost removals if the server module stops sending heartbeats.
        var it = sections.values().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (tick - entry.seen < 300) continue;
            Key key = entry.key;
            it.remove();
            unindex(key);
            invalidateEdges(key, entry, null);
        }
    }

    void invalidateAll() { sections.values().forEach(entry -> entry.mesh = null); }
}
