package com.dirges.kaleidoscope.runtime.effect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EffectClockSnapshotTest {
    @Test void durationsChangeWithoutRebuildingTheLevelMap(){
        var clock=new EffectClock();
        clock.add("test:food",40,0);
        clock.add("test:food",2,1);
        var first=clock.active();
        assertTrue(clock.tick().isEmpty());
        assertSame(first,clock.active());
        assertEquals(1,clock.remaining("test:food"));
        assertTrue(clock.tick().isEmpty());
        assertEquals(0,clock.active().get("test:food"));
        assertEquals(38,clock.remaining("test:food"));
        clock.spend("test:food",38);
        assertTrue(clock.active().isEmpty());
        clock.add("test:food",1,2);
        assertEquals(2,clock.active().get("test:food"));
        assertTrue(clock.tick().contains("test:food"));
        assertTrue(clock.active().isEmpty());
    }

    @Test void removingAndClearingBothInvalidateLevels(){
        var clock=new EffectClock();
        clock.add("test:a",20,1);
        clock.add("test:b",20,2);
        assertEquals(2,clock.active().size());
        clock.remove("test:a");
        assertFalse(clock.active().containsKey("test:a"));
        clock.clear();
        assertTrue(clock.active().isEmpty());
    }
    @Test void rejectedLayerLeavesNoGhostAndCapacityIsReusable() {
        var clock = new EffectClock();
        for (int i = 0; i < 128; i++) clock.add("test:meal", 20, i);
        clock.add("test:meal", 40, 127);
        assertEquals(40, clock.remaining("test:meal"));
        assertThrows(IllegalArgumentException.class, () -> clock.add("test:overflow", 5, 0));
        assertEquals(0, clock.remaining("test:overflow"));
        assertEquals(1, clock.durations().size());
        assertTrue(clock.tick().isEmpty());
        clock.spend("test:meal", 39);
        clock.add("test:one_tick", 1, 1);
        assertEquals(java.util.Set.of("test:one_tick"), clock.tick());
        clock.add("test:another", 1, 1);
        clock.remove("test:meal");
        for (int i = 0; i < 127; i++) clock.add("test:other", 40, i);
        assertTrue(clock.boostNew(java.util.Map.of()));
        assertEquals(80, clock.remaining("test:other"));
        for (int i = 0; i < 126; i++) clock.add("test:new", 5, i);
        assertThrows(IllegalArgumentException.class, () -> clock.add("test:full", 2, 0));
        clock.clear();
        clock.add("test:fresh", 1, 0);
        assertEquals("test:fresh,0,1", clock.encode());
    }

    @Test void savedLayersKeepTheirOrderAndWeakerDurations() {
        String saved = "test:a,0,23;test:a,2,3;test:a,1,9;test:z,255,2147483647";
        var clock = EffectClock.decode(saved);
        assertEquals(saved, clock.encode());
        for (int i = 0; i < 3; i++) clock.tick();
        assertEquals(1, clock.active().get("test:a"));
        assertEquals(6, clock.remaining("test:a"));
        assertEquals("test:a,0,20;test:a,1,6;test:z,255,2147483644", clock.encode());
        assertThrows(IllegalArgumentException.class, () -> EffectClock.decode("test:BAD,0,1"));
    }
}
