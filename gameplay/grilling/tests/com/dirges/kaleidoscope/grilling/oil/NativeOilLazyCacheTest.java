package com.dirges.kaleidoscope.grilling.oil;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeOilLazyCacheTest {
    public static final class Cache { public Object[] entries; }
    public static final class Actor { public Object world = new Object(); public int x = 31, z = -17; }

    @Test void lazyCacheRetainsTrackingAndOnlyInvalidatesOnEpochChanges() throws Exception {
        var lookup = MethodHandles.lookup();
        NativeOilPathBridge.entries = lookup.findGetter(Cache.class,"entries",Object[].class)
                .asType(MethodType.methodType(Object.class,Object.class));
        NativeOilPathBridge.level = lookup.findGetter(Actor.class,"world",Object.class)
                .asType(MethodType.methodType(Object.class,Object.class));
        NativeOilPathBridge.blockX = lookup.findGetter(Actor.class,"x",int.class)
                .asType(MethodType.methodType(int.class,Object.class));
        NativeOilPathBridge.blockZ = lookup.findGetter(Actor.class,"z",int.class)
                .asType(MethodType.methodType(int.class,Object.class));
        NativeOilPathBridge.active = new AtomicBoolean(true);
        NativeOilPathBridge.failed = new AtomicBoolean(false);
        NativeOilPathBridge.drain();
        var cache = new Cache();var actor = new Actor();
        try {
            NativeOilPathBridge.context(cache,actor);
            assertNull(cache.entries);
            assertFalse(NativeOilPathBridge.failed.get());
            assertTrue(NativeOilPathBridge.active.get());
            cache.entries = new Object[]{"cached"};
            NativeOilPathBridge.context(cache,actor);
            assertEquals("cached",cache.entries[0]);
            NativeOilPathBridge.invalidate();
            NativeOilPathBridge.context(cache,actor);
            assertNull(cache.entries[0]);
            var tracking = NativeOilPathBridge.drain().get(cache);
            assertNotNull(tracking);
            assertEquals(1,tracking[2]);assertEquals(-2,tracking[3]);
        } finally {
            NativeOilPathBridge.drain();NativeOilPathBridge.active.set(false);
        }
    }
}
