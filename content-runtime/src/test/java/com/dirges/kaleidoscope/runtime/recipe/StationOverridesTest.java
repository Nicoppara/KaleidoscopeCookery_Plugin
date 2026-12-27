package com.dirges.kaleidoscope.runtime.recipe;

import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StationOverridesTest {
    @TempDir Path dir;
    private StationRecipe recipe(String id, String station) {
        return new StationRecipe(id, station, List.of(Set.of("raw_"+id)), id, 1, 20, "", "");
    }

    @Test void persistsAndResetsWithoutChangingInputs() throws Exception {
        var book = new StationOverrides(dir, Set.of("grill", "shaker"));
        var first = recipe("test:first", "grill");
        var second = recipe("test:second", "grill");
        var definitions = List.of(first, second);
        book.publish(definitions);
        var before = book.all();
        book.save(before, first, second.result());
        assertEquals(second.result(), book.all().getFirst().result());
        assertEquals(first.ingredients(), book.all().getFirst().ingredients());
        assertThrows(IllegalStateException.class, () -> book.save(before, first, null));
        var restarted = new StationOverrides(dir, Set.of("grill", "shaker"));
        restarted.publish(definitions);
        assertEquals(book.all(), restarted.all());
        restarted.publish(List.of(first));
        assertEquals(first, restarted.all().getFirst());
        restarted.publish(definitions);
        restarted.save(restarted.all(), restarted.all().getFirst(), null);
        assertEquals(definitions, restarted.all());
        var reset = new StationOverrides(dir, Set.of("grill", "shaker"));
        reset.publish(definitions);
        assertEquals(definitions, reset.all());
    }

    @Test void aModuleCanOptInItsOwnStation() throws Exception {
        var book = new StationOverrides(dir, Set.of("oven"));
        var bread = recipe("bread", "oven");
        var cake = recipe("cake", "oven");
        var grill = recipe("steak", "grill");
        book.publish(List.of(bread, cake, grill));
        assertFalse(book.supported(grill));
        assertTrue(book.supported(bread));
        book.save(book.all(), bread, "cake");
        assertEquals("cake", book.all().getFirst().result());
    }

    @Test void rejectsOtherStationsAndSpecialProcesses() throws Exception {
        var book = new StationOverrides(dir, Set.of("grill", "shaker"));
        var shaker = recipe("drink", "shaker");
        var press = recipe("oil", "oil_press");
        book.publish(List.of(shaker, press));
        assertThrows(IllegalArgumentException.class, () -> book.save(book.all(), shaker, "oil"));
        assertThrows(IllegalArgumentException.class, () -> book.save(book.all(), press, "oil"));
        assertEquals(List.of(shaker, press), book.all());
    }
}
