package com.dirges.kaleidoscope.grilling.skewers;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.Map;

class SkewerSlotLookupTest {
    @Test void readsOnlyNeededIdsOnce() {
        int[] reads = new int[41];
        var recipe = List.of(Set.of("a"), Set.of("b"), Set.of("a"));
        var result = SkewerBookRules.reserve(recipe, 41, 0, i -> {
            reads[i]++;
            return i == 2 ? "a" : "b";
        }, i -> i == 1 ? 0 : 2);
        assertEquals(Map.of(2, 2, 3, 1), result.amounts());
        assertEquals(2, java.util.Arrays.stream(reads).sum());
        assertEquals(1, reads[2]);
    }
}
