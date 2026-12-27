package com.dirges.kaleidoscope.cookery.cooking;

import java.util.*;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SourceCookbookTest {
    private static final Key BEEF = Key.of("minecraft:beef");
    private static final Key STEAK = Key.of("minecraft:cooked_beef");
    private static final Key ALT = Key.of("example:other");
    private static final ApplianceType POT = ApplianceType.POT;

    private static ExactFoodRecipe batch(int count) {
        return new ExactFoodRecipe(Key.of("example:steak/" + count), STEAK, POT,
                Collections.nCopies(count, BEEF), List.of(), null, count, 200, 3,
                Collections.nCopies(count, Set.of(ALT, BEEF)));
    }

    @Test void oneIconPerDishShowsAllBatchSizesAndIngredients() {
        var single = batch(1);
        var large = batch(9);
        var ratio = List.of(batch(2));
        var book = new SourceCookbook(List.of(large, single), ratio, List.of(), new ProportionalRecipes(ratio));
        var variants = book.dishes(POT).get(STEAK);
        assertEquals(List.of(single, large, ratio.getFirst()), variants.stream().map(SourceCookbook.Variant::recipe).toList());
        assertTrue(variants.getLast().proportional());
        assertEquals(List.of(BEEF, ALT), variants.get(1).options(8));
        assertSame(book.find(large.id()), book.find(large.id()));
        assertEquals(9, book.find(large.id()).perfect().get(BEEF));
        assertThrows(UnsupportedOperationException.class, variants::clear);
        assertThrows(UnsupportedOperationException.class, () -> book.dishes(POT).clear());
        assertTrue(book.dishes(ApplianceType.STOCKPOT).isEmpty());
    }

    @Test void suppressOnlyEquivalentFallbacksAndKeepRegisteredPriority() {
        var exact = batch(1);
        var duplicate = FlexFoodRecipe.of(Key.of("example:duplicate"), STEAK, POT, Map.of(ALT,1),List.of(),null);
        var distinct = FlexFoodRecipe.of(exact.id(), STEAK, POT, Map.of(Key.of("example:other_beef"),1),List.of(),null);
        var extra = FlexFoodRecipe.of(Key.of("example:other_bowl"), STEAK, POT, Map.of(BEEF,1),List.of(),ALT);
        var book = new SourceCookbook(List.of(exact), List.of(), List.of(duplicate,distinct,extra),
                new ProportionalRecipes(List.of()));
        assertEquals(List.of(distinct,extra), book.additional(POT));
        assertSame(duplicate, book.find(duplicate.id()));
        assertEquals(exact.displayRecipe(),book.find(exact.id()));
        assertNull(book.find(Key.of("unknown:recipe")));
    }
}
