package com.dirges.kaleidoscope.grilling.oil;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongPredicate;
import net.kaleidoscope.lib.api.client.ClientPayload;
import net.kaleidoscope.lib.api.client.OilSection;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OilViewSyncTest {
    @Test void lateUnloadCannotEraseReplacement() {
        var section = new OilViewSync.Section();
        Object old = new Object(), current = new Object();
        assertTrue(section.update(0, old, (byte)1));
        assertTrue(section.update(0, current, (byte)1));
        assertTrue(section.update(0, old, (byte)0));
        assertTrue(section.update(0, current, (byte)48));
        assertFalse(section.update(0, current, (byte)0));
    }
    @Test void stationaryViewerChecksOnlyVisibleColumnsAndReceivesChanges() {
        var field = new OilViewSync.Field();
        Object owner = new Object();
        for (int i = 0; i < 1000; i++) field.update(i * 16, 0, 0, owner, (byte) 1);
        field.update(0, 16, 0, owner, (byte) 2);
        var viewer = new OilViewSync.Viewer(field);
        var packets = new ArrayList<ClientPayload>();
        var checks = new AtomicInteger();
        LongPredicate visible = chunk -> { checks.incrementAndGet(); return chunk == 0; };
        viewer.sync(10, true, visible, packets::add);
        assertEquals(2, packets.size());
        packets.clear();
        checks.set(0);
        viewer.sync(11, true, visible, packets::add);
        assertEquals(1, checks.get());
        assertTrue(packets.isEmpty());
        field.update(0, 16, 0, owner, (byte) 12);
        field.update(0, 0, 0, owner, (byte) 0);
        viewer.sync(12, true, visible, packets::add);
        assertEquals(2, packets.size());
        assertEquals(0, OilSection.decode(packets.getFirst().bytes()).cells().length);
        assertEquals(12, OilSection.decode(packets.getLast().bytes()).cells()[0]);
        packets.clear();
        viewer.sync(131, true, visible, packets::add);
        assertTrue(packets.isEmpty());
        viewer.sync(132, true, visible, packets::add);
        assertEquals(1, packets.size());
        field.update(0, 16, 0, owner, (byte) 0);
        viewer.sync(133, true, visible, packets::add);
        assertEquals(0, OilSection.decode(packets.getLast().bytes()).cells().length);
    }

    @Test void loadReentryUnloadAndReadinessRespectThePlayerView() {
        var field = new OilViewSync.Field();
        Object owner = new Object();
        field.update(-1, -1, -1, owner, (byte) 48);
        var viewer = new OilViewSync.Viewer(field);
        var packets = new ArrayList<ClientPayload>();
        viewer.sync(1, true, key -> false, packets::add);
        assertTrue(packets.isEmpty());
        viewer.loaded(-1, -1);
        viewer.sync(2, true, key -> key == -1L, packets::add);
        assertEquals(1, packets.size());
        var section = OilSection.decode(packets.getFirst().bytes());
        assertEquals(-1, section.y());
        assertEquals(48, section.cells()[4095]);
        viewer.sync(3, true, key -> false, packets::add);
        assertEquals(1, packets.size());
        viewer.loaded(-1, -1);
        viewer.sync(4, true, key -> true, packets::add);
        assertEquals(2, packets.size());
        viewer.loaded(-1, -1);
        viewer.sync(5, true, key -> true, packets::add);
        assertEquals(3, packets.size());
        viewer.sync(6, false, key -> true, packets::add);
        assertEquals(0, OilSection.decode(packets.getLast().bytes()).cells().length);
        viewer.sync(7, true, key -> true, packets::add);
        assertEquals(5, packets.size());
        field.update(16, 1, 0, owner, (byte) 5);
        viewer.sync(8, true, key -> true, packets::add);
        assertEquals(6, packets.size());
        assertEquals(1, OilSection.decode(packets.getLast().bytes()).x());
    }

    @Test void packetBudgetCarriesRemainingSectionsToTheNextTick() {
        var field = new OilViewSync.Field();
        Object owner = new Object();
        for (int y = 0; y < 7 * 16; y++) {
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) field.update(x, y, z, owner, (byte) 1);
        }
        var viewer = new OilViewSync.Viewer(field);
        var packets = new ArrayList<ClientPayload>();
        viewer.sync(1, true, key -> true, packets::add);
        assertEquals(6, packets.size()); // as before, stop after crossing 64 KiB
        viewer.sync(2, true, key -> true, packets::add);
        assertEquals(7, packets.size());
        assertEquals(7, packets.stream().map(p -> OilSection.decode(p.bytes()).y()).distinct().count());
    }
}
