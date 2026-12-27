package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.ExactFoodRecipe;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingBoardRecipe;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingMode;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingResult;
import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension;
import java.util.List;
import java.util.stream.IntStream;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KitchenExtensionTest {
    @Test void vinegarResolvesForExactRecipesOnlyWhileRegistered() {
        var registry = FoodRecipeRegistry.instance();
        var rice = Key.of("test:rice");
        var recipe = new ExactFoodRecipe(Key.of("test:vinegar_rice"), Key.of("test:cooked_rice"),
                ApplianceType.POT, List.of(CookeryVinegar.FULL, rice), List.of(), null, 2, 0, 4);
        registry.registerExact(recipe);
        var actual = List.of(rice, CookeryVinegar.CONTENTS);
        var original = KitchenExtension.active();
        assertTrue(registry.findExactRecipe(ApplianceType.POT, actual, null).isEmpty());
        try (var extension = new KitchenExtension() {
            @Override public List<Key> ingredients(List<Key> values) { return CookeryVinegar.normalize(values); }
        }) {
            extension.register();
            assertSame(extension, KitchenExtension.active());
            var conflicting = new KitchenExtension() {};
            assertThrows(IllegalStateException.class, conflicting::register);
            conflicting.close();
            assertEquals(recipe, registry.findExactRecipe(ApplianceType.POT, actual, null).orElseThrow());
            var plan = registry.planFlex(ApplianceType.POT, actual, null, 1);
            assertEquals(recipe.id(), plan.recipeId());
            assertEquals(4, plan.workRequired());
            assertEquals(2, plan.outputs().getFirst().count());
            assertTrue(registry.findExactRecipe(ApplianceType.POT, List.of(rice), null).isEmpty());
            assertSame(CookeryVinegar.CONTENTS, actual.getLast());
        }
        assertSame(original, KitchenExtension.active());
        assertTrue(registry.findExactRecipe(ApplianceType.POT, actual, null).isEmpty());
    }

    @Test void choppingRecognizesBothSourceCountsButPreservesEditedRecipes() {
        var rule = new KitchenChoppingOverrides.Profile(Key.of("kaleidoscopecookery:chop_raw_cow_offal_from_beef"),
                Key.of("minecraft:beef"), Key.of("kaleidoscopecookery:raw_cow_offal"),
                Key.of("kaleidoscope_grilling:beef_chunks"), 2, 5, 5);
        var models = IntStream.range(0, 5).mapToObj(i -> "cb:block/custom/cook/block/chopping_board/raw_cow_offal/" + i).toList();
        for (int count : new int[]{2, 3, 4}) {
            var original = new ChoppingBoardRecipe(rule.target(), rule.input(), 5, models, ChoppingMode.SINGLE,
                    List.of(new ChoppingResult(rule.expected(), count, 100)), List.of());
            var adapted = KitchenChoppingOverrides.replace(rule, original);
            if (count == 4) assertSame(original, adapted);
            else assertEquals(List.of(new ChoppingResult(rule.result(), 2, 100)), adapted.results());
            assertEquals(count, original.results().getFirst().count());
            assertSame(adapted, KitchenChoppingOverrides.replace(rule, adapted));
        }
        var custom = new ChoppingBoardRecipe(rule.target(), rule.input(), 5, List.of("test:custom"),
                ChoppingMode.SINGLE, List.of(new ChoppingResult(rule.expected(), 3, 100)), List.of());
        assertSame(custom, KitchenChoppingOverrides.replace(rule, custom));
    }
}
