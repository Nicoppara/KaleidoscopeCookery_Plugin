package com.dirges.kaleidoscope.runtime.world.compat;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FeatureDecorationBridgeTest {
    private final AtomicInteger reads = new AtomicInteger();
    private final Object entry = new Object();

    public Object features(Object level) {
        reads.incrementAndGet();
        return entry;
    }

    private void register(Consumer<Object[]> placement, Consumer<Object[]> pepper) throws Exception {
        FeatureDecorationBridge.featuresMethod = getClass().getMethod("features", Object.class);
        Function<Object, Object[]> plan = view -> new Object[] {new Object[] {view}};
        FeatureDecorationBridge.providers = new Object[][] {{new Object(), plan, placement}};
        FeatureDecorationBridge.stageCallbacks = new Object[][] {{new Object(), 7, pepper}};
    }

    @AfterEach
    void clear() {
        while (FeatureDecorationBridge.depth() != 0) FeatureDecorationBridge.end();
        FeatureDecorationBridge.providers = new Object[0][];
        FeatureDecorationBridge.stageCallbacks = new Object[0][];
        FeatureDecorationBridge.featuresMethod = null;
    }

    @Test
    void pinsOnceAndSkipsOnlyTheFeatureAlreadyHandledByTheSharedLoop() throws Exception {
        var peppers = new AtomicInteger();
        var sources = new AtomicInteger();
        register(args -> sources.incrementAndGet(), args -> {
            assertEquals(7, args[6]);
            assertEquals(true, args[7]);
            peppers.incrementAndGet();
        });
        FeatureDecorationBridge.begin(this, (Runnable) () -> {});
        assertTrue(FeatureDecorationBridge.ensurePinned(this));
        assertFalse(FeatureDecorationBridge.ensurePinned(this));
        assertSame(entry, FeatureDecorationBridge.pinned());
        assertEquals(1, reads.get());
        for (int stage : new int[]{6, 7, 8}) {
            FeatureDecorationBridge.decorate(this, this, List.of(), this, this, 19, stage, Set.of());
        }
        assertEquals(1, peppers.get());
        assertEquals(3, sources.get());
        FeatureDecorationBridge.markFeature(new Object());
        assertFalse(FeatureDecorationBridge.shouldSkip());
        FeatureDecorationBridge.markFeature(entry);
        assertTrue(FeatureDecorationBridge.shouldSkip());
        assertFalse(FeatureDecorationBridge.shouldSkip());
        FeatureDecorationBridge.end();
        assertEquals(0, FeatureDecorationBridge.depth());
    }

    @Test
    void missingCaptureCannotSuppressCraftEngineOrConsumeTheParent() throws Exception {
        register(args -> fail(), args -> assertEquals(false, args[7]));
        FeatureDecorationBridge.begin(this, (Runnable) () -> {});
        assertTrue(FeatureDecorationBridge.ensurePinned(this));
        FeatureDecorationBridge.begin(this, null);
        assertFalse(FeatureDecorationBridge.ensurePinned(this));
        FeatureDecorationBridge.decorate(this, this, List.of(), this, this, 19, 7, Set.of());
        FeatureDecorationBridge.markFeature(entry);
        assertFalse(FeatureDecorationBridge.shouldSkip());
        FeatureDecorationBridge.end();
        assertEquals(1, FeatureDecorationBridge.depth());
        assertSame(entry, FeatureDecorationBridge.pinned());
        assertEquals(1, reads.get());
    }

    @Test
    void stageOnlyListenersDoNotResolveTheEntireFeatureTable() throws Exception {
        var peppers = new AtomicInteger();
        register(args -> fail(), args -> peppers.incrementAndGet());
        FeatureDecorationBridge.providers = new Object[0][];
        FeatureDecorationBridge.begin(this, (Runnable) () -> {});
        assertFalse(FeatureDecorationBridge.ensurePinned(this));
        FeatureDecorationBridge.decorate(this, this, List.of(), this, this, 19, 7, Set.of());
        assertEquals(1, peppers.get());
        assertEquals(0, reads.get());
    }

    @Test
    void failureDuringResolutionUnwindsOnlyItsOwnFrame() throws Exception {
        register(args -> fail(), args -> fail());
        FeatureDecorationBridge.begin(this, (Runnable) () -> {});
        FeatureDecorationBridge.ensurePinned(this);
        Function<Object, Object[]> failure = view -> { throw new IllegalArgumentException("bad view"); };
        FeatureDecorationBridge.providers = new Object[][] {{this, failure, null}};
        FeatureDecorationBridge.begin(this, (Runnable) () -> {});
        assertThrows(IllegalArgumentException.class, () -> FeatureDecorationBridge.ensurePinned(this));
        assertEquals(1, FeatureDecorationBridge.depth());
        assertSame(entry, FeatureDecorationBridge.pinned());
    }
}
