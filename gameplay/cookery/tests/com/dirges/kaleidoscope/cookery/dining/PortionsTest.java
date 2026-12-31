package com.dirges.kaleidoscope.cookery.dining;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PortionsTest {
    private static final String AIR = "minecraft:air", APPLE = "minecraft:apple";

    @Test void takeRefillAndRecoverEmptyBowl() {
        for (int capacity = 3; capacity <= 5; capacity++) {
            var plate = new Portions(APPLE, capacity, false, "");
            assertNull(plate.change("ground", APPLE));
            String state = "ground";
            for (int i = 0; i < capacity; i++) {
                var take = plate.change(state, i % 2 == 0 ? AIR : "minecraft:stick");
                assertEquals(List.of(APPLE), take.output());
                assertEquals(state, plate.change(take.next(), APPLE).next());
                state = take.next();
            }
            var empty = plate.change(state, AIR);
            assertTrue(empty.remove());
            assertEquals(List.of("minecraft:bowl"), empty.output());
        }
    }

    @Test void berriesArePairedAndCannotBeRefilled() {
        var pair = List.of("minecraft:sweet_berries", "minecraft:glow_berries");
        var plate = new Portions(pair.getFirst(), 4, false, pair.getLast());
        for (String held : pair) {
            var change = plate.change("stage_2", held);
            assertFalse(change.add());
            assertEquals(pair, change.output());
            assertEquals("stage_3", change.next());
        }
        assertEquals(List.of("minecraft:bowl"), plate.change("stage_4", AIR).output());
    }

    @Test void stacksConsumeAtMostCapacityAndReturnExactlyThatMany() {
        for (int capacity : List.of(4, 5)) {
            var stack = new Portions("test:food", capacity, true, "");
            assertNull(stack.change("ground", APPLE));
            String state = "ground";
            for (int i = 1; i < capacity; i++) {
                var add = stack.change(state, stack.food());
                assertTrue(add.add());
                assertTrue(add.output().isEmpty());
                state = add.next();
            }
            assertNull(stack.change(state, stack.food()));
            for (int i = 0; i < capacity; i++) {
                var take = stack.change(state, AIR);
                assertEquals(List.of(stack.food()), take.output());
                state = take.next();
            }
            assertNull(state);
            for (String invalid : List.of("stage_0", "stage_6", "wall", "stage_-1"))
                assertNull(stack.change(invalid, AIR));
        }
    }
}
