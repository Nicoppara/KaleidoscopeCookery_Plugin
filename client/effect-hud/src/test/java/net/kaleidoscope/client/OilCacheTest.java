package net.kaleidoscope.client;

import net.kaleidoscope.lib.api.client.OilSection;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class OilCacheTest {
    @Test void allKindsLevelsAndNegativePositions() {
        Map<Integer, Byte> cells = new HashMap<>();
        for (int i = 0; i < 4096; ++i) cells.put(i, (byte)(1 + i % 48));
        byte[] full = OilSection.encode(-1, -2, -3, cells);
        assertEquals(OilSection.MAX_BYTES, full.length);
        var cache = new OilCache<Object>();
        cache.accept(OilSection.decode(full));
        for (int i = 0; i < 4096; ++i)
            assertEquals(1 + i % 48, cache.cell(-16+(i&15), -32+(i>>8), -48+((i>>4)&15)));
        cache.accept(OilSection.decode(OilSection.encode(-1, -2, -3, Map.of())));
        assertTrue(cache.empty());
        assertNull(OilSection.decode(Arrays.copyOf(full, full.length - 1)));
        assertNull(OilSection.decode(new byte[OilSection.MAX_BYTES + 3]));
        assertNull(OilSection.decode(new byte[11]));
        full[14] = 49;
        assertNull(OilSection.decode(full));
        full[14] = 1;
        full[15] = full[12]; full[16] = full[13];
        assertNull(OilSection.decode(full));
    }

    @Test void updateHeartbeatUnloadExpiryAndDisconnect() {
        var cache = new OilCache<Object>();
        var source = OilSection.decode(OilSection.encode(0, 0, 0, Map.of(4095, (byte)1)));
        cache.accept(source);
        var entry = cache.entries().iterator().next();
        entry.mesh = new Object();
        for (int i=0; i<240; i++) cache.advance();
        cache.accept(source);
        for (int i=0; i<100; i++) cache.advance();
        assertSame(entry, cache.get(new OilCache.Key(0, 0, 0)));
        assertNotNull(entry.mesh);
        cache.blockChanged(16,16,16);
        assertNull(entry.mesh);
        entry.mesh = new Object();
        cache.accept(OilSection.decode(OilSection.encode(1,0,0,Map.of(0,(byte)2))));
        assertNull(entry.mesh);
        entry.mesh = new Object();
        cache.chunk(1,0,true);
        assertNull(entry.mesh);
        assertEquals(0,cache.cell(16,0,0));
        cache.accept(OilSection.decode(OilSection.encode(0,0,0,Map.of(0,(byte)48))));
        assertEquals(0,cache.cell(15,15,15));
        for (int i=0; i<300; i++) cache.advance();
        assertTrue(cache.empty());
        cache.accept(source);
        cache.clear();
        assertTrue(cache.empty());
    }
    @Test void columnUnloadAndExpiryOnlyInvalidateNeighbours() {
        var cache = new OilCache<Object>();
        var low = new OilCache.Key(-2, -1, -3);
        var high = new OilCache.Key(-2, 6, -3);
        var diagonal = new OilCache.Key(-1, -1, -2);
        var far = new OilCache.Key(5, -1, -3);
        for (var key : List.of(low, high, diagonal, far)) {
            cache.accept(new OilSection(key.x(), key.y(), key.z(), new byte[4096]));
        }
        for (var entry : cache.entries()) entry.mesh = new Object();
        cache.chunk(-2, -3, true);
        assertNull(cache.get(low));
        assertNull(cache.get(high));
        assertNull(cache.get(diagonal).mesh);
        assertNotNull(cache.get(far).mesh);
        cache.accept(section(-2, -1, -3, 4095));
        for (int i = 0; i < 200; i++) cache.advance();
        for (var key : List.of(diagonal, far)) {
            cache.accept(new OilSection(key.x(), key.y(), key.z(), new byte[4096]));
            cache.get(key).mesh = new Object();
        }
        for (int i = 0; i < 100; i++) cache.advance();
        assertNull(cache.get(low));
        assertNull(cache.get(diagonal).mesh);
        assertNotNull(cache.get(far).mesh);
        cache.chunk(-2, -3, true);
        cache.clear();
        cache.accept(new OilSection(5, -1, -3, new byte[4096]));
        cache.chunk(-2, -3, false);
        cache.chunk(5, -3, true);
        assertTrue(cache.empty());
    }

    private static OilSection section(int x, int y, int z, int... indices) {
        byte[] cells = new byte[indices.length == 0 ? 0 : 4096];
        for (int i : indices) cells[i] = 1;
        return new OilSection(x, y, z, cells);
    }

    @Test void onlyCellsInTheFluidSamplingNeighbourhoodRebuildTheMesh() {
        var cache = new OilCache<Object>();
        cache.accept(section(-1, 0, 1, OilSection.index(8, 8, 8)));
        var entry = cache.get(-1, 0, 1);
        assertEquals(1, entry.occupied.cardinality());
        int rebuilds = 0;
        Object mesh = new Object();
        for (int x = -16; x < 0; x++) for (int z = 16; z < 32; z++) for (int y = 0; y < 16; y++) {
            entry.mesh = mesh;
            cache.blockChanged(x, y, z);
            boolean close = Math.abs(x + 8) <= 1 && Math.abs(y - 8) <= 1 && Math.abs(z - 24) <= 1;
            assertEquals(close, entry.mesh == null);
            if (entry.mesh == null) rebuilds++;
        }
        assertEquals(27, rebuilds);
    }

    @Test void changedCellsInvalidateOnlyTouchedEdgesIncludingRemovalsAndDifferentOilKinds() {
        var cache = new OilCache<Object>();
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++)
            cache.accept(section(x, y, z, OilSection.index(x > 0 ? 0 : 15, y > 0 ? 0 : 15, z > 0 ? 0 : 15)));
        Object mesh = new Object();
        for (var entry : cache.entries()) entry.mesh = mesh;
        int middle = OilSection.index(8, 8, 8);
        cache.accept(section(0, 0, 0, 4095, middle));
        for (var entry : cache.entries()) assertEquals(entry == cache.get(0, 0, 0), entry.mesh == null);
        var changed = section(0, 0, 0, 4095, middle);
        changed.cells()[4095] = 48;
        cache.accept(changed);
        for (var entry : cache.entries()) {
            var key = entry.key;
            assertEquals(key.x() >= 0 && key.y() >= 0 && key.z() >= 0, entry.mesh == null);
            entry.mesh = mesh;
        }
        cache.accept(section(0, 0, 0));
        assertNull(cache.get(0, 0, 0));
        for (var entry : cache.entries()) {
            var key = entry.key;
            assertEquals(key.x() >= 0 && key.y() >= 0 && key.z() >= 0, entry.mesh == null);
            entry.mesh = mesh;
        }
        cache.accept(section(0, 0, 0, 0));
        for (var entry : cache.entries()) {
            var key = entry.key;
            assertEquals(key.x() <= 0 && key.y() <= 0 && key.z() <= 0, entry.mesh == null);
        }
    }

    @Test void lightChangesIncludeOnlySampledVerticalNeighbours() {
        var cache = new OilCache<Object>();
        cache.accept(section(0, -1, 0, 4095));
        cache.accept(section(0, 0, 0, 0));
        cache.accept(section(0, 1, 0, 255));
        cache.accept(section(1, 0, 0, 0));
        for (var entry : cache.entries()) entry.mesh = new Object();
        cache.lightChanged(0, 0, 0);
        assertNull(cache.get(0, -1, 0).mesh);
        assertNull(cache.get(0, 0, 0).mesh);
        assertNull(cache.get(0, 1, 0).mesh);
        assertNotNull(cache.get(1, 0, 0).mesh);
        cache.accept(section(0, -1, 0, 0));
        cache.accept(section(0, 1, 0, 256));
        for (var entry : cache.entries()) entry.mesh = new Object();
        cache.lightChanged(0, 0, 0);
        assertNotNull(cache.get(0, -1, 0).mesh);
        assertNotNull(cache.get(0, 1, 0).mesh);
    }
}
