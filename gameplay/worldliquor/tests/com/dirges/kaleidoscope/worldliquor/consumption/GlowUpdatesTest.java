package com.dirges.kaleidoscope.worldliquor.consumption;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;

class GlowUpdatesTest {
    @Test void rangeUsesThreeDimensionsAndIncludesTheBoundary() {
        UUID id = UUID.randomUUID();
        var origin = new ThreatTracker.Point(id, 1, 2, 3);
        assertTrue(origin.sees(new ThreatTracker.Point(id, 1, 34, 3)));
        assertFalse(origin.sees(new ThreatTracker.Point(id, 1, 34, 3.01)));
        assertFalse(origin.sees(new ThreatTracker.Point(UUID.randomUUID(), 1, 2, 3)));
    }

    @Test void repeatedChangesShareOneDrainAndDoNotLoseReentrantWork() {
        var queue = new GlowUpdates<Integer>();
        assertTrue(queue.offer(1));
        assertFalse(queue.offer(1));
        assertFalse(queue.offer(2));
        var received = new HashSet<Integer>();
        queue.drain(id -> {
            assertTrue(received.add(id));
            if (id == 1) queue.offer(3);
            return true;
        });
        assertEquals(Set.of(1,2,3), received);
        assertTrue(queue.offer(4));
        queue.cancel();
        assertTrue(queue.offer(4));
        assertFalse(queue.drain(id -> false));
    }
}
