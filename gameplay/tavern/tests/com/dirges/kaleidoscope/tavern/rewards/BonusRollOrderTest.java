package com.dirges.kaleidoscope.tavern.rewards;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;

class BonusRollOrderTest {
    @Test void keepsDrawsInterleavedAndFiltersDuplicates() {
        var calls = new StringBuilder();
        var draws = new ArrayDeque<>(List.of(.9, .1, .2, .8, .7));
        var result = BonusLootRolls.<String,String>bonus(Set.of("a"), new HashSet<>(), 9, .5f,
                () -> { calls.append('d'); return draws.removeFirst(); },
                accept -> { calls.append('r'); accept.accept("a"); accept.accept("b"); }, s -> s);
        assertEquals("ddrdrdd", calls.toString());
        assertEquals(List.of("b"), result);
    }

    @Test void restoresMarkersOnFailure() {
        Set<Object> visiting = new HashSet<>(Set.of("old"));
        assertThrows(IllegalStateException.class, () -> BonusLootRolls.<String,String>bonus(
                Set.of(), visiting, 0, 1, () -> 0, accept -> {
                    visiting.add("new");
                    throw new IllegalStateException();
                }, s -> s));
        assertEquals(Set.of("old"), visiting);
    }
}
