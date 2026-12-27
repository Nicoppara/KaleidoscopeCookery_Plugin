package com.dirges.kaleidoscope.end.excavation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExcavationProgressTest {
    @Test void interruptedStrokeKeepsCountAndMovesDeadline() {
        var first = ExcavationProgress.EMPTY.touch(0).advance();
        var blocked = first.touch(9);
        assertEquals(10, blocked.readyAt());
        assertEquals(1, blocked.count());
        assertSame(blocked, blocked.decay(48));
        assertEquals(ExcavationProgress.EMPTY, blocked.decay(49));
    }

    @Test void resumesWithBoundedTimersAndLosesTwoEveryFourTicks() {
        var state = new ExcavationProgress(9, 9999, 9999).resume(100);
        assertEquals(110, state.readyAt());
        for (int tick = 140, count = 9; count > 0; tick += 4, count -= 2) {
            assertSame(state, state.decay(tick - 1));
            state = state.decay(tick);
            assertEquals(Math.max(0, count - 2), state.count());
        }
        assertEquals(ExcavationProgress.EMPTY, state);
    }
}
