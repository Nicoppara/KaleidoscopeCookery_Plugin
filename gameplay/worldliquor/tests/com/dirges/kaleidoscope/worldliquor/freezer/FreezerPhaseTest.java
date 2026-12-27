package com.dirges.kaleidoscope.worldliquor.freezer;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FreezerPhaseTest {
    @Test void restoredBatchPublishesOnceAndCanRollBackExtraction() {
        var state = new FreezerState();
        var batch = new FreezerState.Batch("ice", "cube", 4, 2, "ice", java.util.Set.of());
        state.restore("water", 50, batch, 2, 0);
        assertEquals(0, state.take(2));
        assertFalse(state.tick());
        assertThrows(IllegalArgumentException.class, () -> state.restore("", 0, batch, 1, 1));
        assertEquals(1, state.remaining());
        assertTrue(state.tick());
        assertFalse(state.tick());
        assertEquals(0, state.drain(50, false));
        assertEquals(4, state.take(8));
        assertTrue(state.mutable());
        state.output(4);
        assertFalse(state.mutable());
        assertEquals(4, state.output());
    }

    @Test void invalidRecipeSnapshotDoesNotConsumeFluid() {
        var state = new FreezerState();
        state.fill("water", 1000, false);
        var invalid = new FreezerRecipe("bad", "water", 100, java.util.List.of(), "ice", 1, 1, "", java.util.Set.of());
        assertThrows(IllegalArgumentException.class, () -> state.begin(invalid));
        assertEquals(1000, state.amount());
    }
}
