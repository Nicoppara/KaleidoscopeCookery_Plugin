package com.dirges.kaleidoscope.grilling.skewers;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;

class SkewerStatePackingTest {
    @Test void packedStates() {
        for (int code = 0; code < 1000; code++) {
            int[] digits = {code / 100, code / 10 % 10, code % 10};
            for (int n = 1; n <= 3; n++) {
                int expected = 0;
                for (int i = 0; i < 3; i++) expected = expected * 4 + (i < n ? SkewerModelState.variant(digits[i]) : 0);
                assertEquals(expected, SkewerModelState.state("a:b", 3, Arrays.copyOf(digits, n)));
            }
        }
        int hash = 31 * "kaleidoscope_grilling".hashCode() + "secret_skewer".hashCode();
        int expected = 0;
        for (int slot = 0; slot < 3; slot++) expected = expected * 4 + 1 + Math.floorMod(hash + 31 * slot, 3);
        assertEquals(expected, SkewerModelState.state("kaleidoscope_grilling:raw_secret_skewer", 3, new int[0]));
    }

    @Test void preservesUnownedTail() {
        var original = List.of(1, 2, 3);
        var next = SkewerModelState.prefix(original, List.of(4));
        assertEquals(List.of(4, 2, 3), next);
        next.clear();
        assertEquals(3, original.size());
    }
}
