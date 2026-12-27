package com.dirges.kaleidoscope.grilling.pantry;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PressSearchTest {
    @Test void everyColumnIsVisitedOnceAcrossNegativeAndPositiveChunkEdges() {
        for (int west = -48; west <= 48; west++) {
            int visited = 0;
            for (int chunk = west >> 4; chunk <= (west + 8) >> 4; chunk++) {
                int mask = OilPressContainerApi.columns(west, chunk);
                assertEquals(0, visited & mask);
                for (int i = 0; i < 9; i++) assertEquals(((west + i) >> 4) == chunk, (mask & 1 << i) != 0);
                visited |= mask;
            }
            assertEquals(511, visited);
        }
    }
}
