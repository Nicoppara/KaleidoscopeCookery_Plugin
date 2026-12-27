package com.dirges.kaleidoscope.tavern.signage;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BoardRowTest {
    @Test void prefersClockwiseThenCentreThenCounterclockwise() {
        for (int mask = 0; mask < 32; mask++) {
            int available = mask;
            var row = BoardRow.choose(i -> (available & (1 << (i + 2))) == 0 ? null : i);
            if ((mask & 28) == 28) assertEquals(new BoardRow<>(2, 1, 0), row);
            else if ((mask & 14) == 14) assertEquals(new BoardRow<>(1, 0, -1), row);
            else if ((mask & 7) == 7) assertEquals(new BoardRow<>(0, -1, -2), row);
            else assertNull(row);
        }
    }

    @Test void doesNotRecheckSharedCellsOrReadBeyondTheChosenRow() {
        var checked = new java.util.HashSet<Integer>();
        assertEquals(new BoardRow<>(1,0,-1), BoardRow.choose(i -> {
            assertTrue(checked.add(i));
            assertNotEquals(-2, i);
            return i == 2 ? null : i;
        }));
    }
}
