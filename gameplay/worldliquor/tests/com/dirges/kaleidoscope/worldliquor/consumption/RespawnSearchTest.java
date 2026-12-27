package com.dirges.kaleidoscope.worldliquor.consumption;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RespawnSearchTest {
    @Test void preservesPriorityAcrossNegativeChunkEdges() {
        for (int x : new int[]{-17, -16, -1, 0, 8, 15, 16}) {
            var base = new CocktailRespawn.Pos(x, 80, -1);
            var parts = CocktailRespawn.partitions(base);
            assertTrue(parts.size() <= 4);
            assertEquals(337, parts.values().stream().mapToInt(java.util.BitSet::cardinality).sum());
            for (int mod : new int[]{1, 7, 13, 89, 9999}) {
                java.util.function.Predicate<CocktailRespawn.Pos> safe = p -> (p.x()*3 + p.y()*5 + p.z()) % mod == 0;
                int first = Integer.MAX_VALUE;
                for (var slice : parts.values()) first = Math.min(first, CocktailRespawn.firstSafe(base, slice, safe));
                assertEquals(CocktailRespawn.select(base, safe),
                        first == Integer.MAX_VALUE ? base : CocktailRespawn.candidate(base, first));
            }
        }
    }

    @Test void stopsAfterFirstSafePositionInEachChunk() {
        var base = new CocktailRespawn.Pos(8, 64, 8);
        var indices = CocktailRespawn.partitions(base).values().iterator().next();
        assertEquals(0, CocktailRespawn.firstSafe(base, indices, p -> { assertEquals(base,p); return true; }));
    }
}
