package com.dirges.kaleidoscope.grilling.skewers;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.Collections;
import java.util.List;

class PlateRenderingTest {
    @Test void colorsKeepSlotBoundariesAndIndependentResults() {
        var part = Collections.nCopies(352, 0x112233);
        var plate = List.of(List.<Integer>of(), part);
        var colors = SkewerPlateModel.modelColors(plate);
        assertEquals(1760, colors.size());
        for (int i = 0; i < colors.size(); i++) {
            assertEquals(i >= 352 && i < 704 ? 0x112233 : 0xFFFFFF, colors.get(i));
        }
        colors.set(352, 0);
        assertEquals(0x112233, SkewerPlateModel.modelColors(plate).get(352));
        assertThrows(IllegalArgumentException.class, () -> SkewerPlateModel.modelColors(List.of(List.of(0))));
        assertThrows(IllegalArgumentException.class, () -> SkewerPlateModel.modelColors(List.of(Collections.nCopies(352, 0x1000000))));
    }

    @Test void modelVariants() {
        for (int i = 0; i < 64; i++) {
            int expected = i < 16 ? 0 : i % 16 < 4 ? i - i % 16 : i;
            assertEquals(Integer.toString(expected), SkewerPlateModel.modelStrings(List.of("a"), List.of(i)).get(5));
        }
        assertEquals(List.of(1f, 31f, 0f, 0f, 0f, 0f), SkewerPlateModel.modelFloats(List.of(31)));
        assertThrows(IllegalArgumentException.class, () -> SkewerPlateModel.modelFloats(List.of(32)));
    }
}
