package com.dirges.kaleidoscope.tavern.signage;

import java.util.function.IntFunction;

/** Position zero is the newly placed sign. Positive offsets follow the clockwise edge. */
record BoardRow<T>(T left, T middle, T right) {
    static <T> BoardRow<T> choose(IntFunction<T> available) {
        T placed = available.apply(0);
        if (placed == null) return null;
        T clockwise = available.apply(1);
        if (clockwise != null) {
            T end = available.apply(2);
            if (end != null) return new BoardRow<>(end, clockwise, placed);
        }
        T opposite = available.apply(-1);
        if (opposite == null) return null;
        if (clockwise != null) return new BoardRow<>(clockwise, placed, opposite);
        T end = available.apply(-2);
        return end == null ? null : new BoardRow<>(placed, opposite, end);
    }
}
