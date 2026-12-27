package com.dirges.kaleidoscope.cookery.cooking;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;

class ExactFoodRecipeTest {
    @Test void milkTeaAcceptsMixedBagsOnlyWithMilkAndExactCount() {
        Key milk=Key.of("minecraft:milk_bucket"), bag=Key.of("kaleidoscopecookery:barley_tea_bag");
        var r=new ExactFoodRecipe(Key.of("test:milk"),Key.of("kaleidoscopecookery:clay_pot_milk_tea"),
                ApplianceType.STOCKPOT,List.of(bag,bag),List.of(milk),Key.of("minecraft:flower_pot"),2,300,0);
        assertEquals(6,ExactFoodRecipe.TEA_BAGS.size());
        for (var other : ExactFoodRecipe.TEA_BAGS)
            assertTrue(r.matches(ApplianceType.STOCKPOT,List.of(bag,other),milk));
        assertFalse(r.matches(ApplianceType.STOCKPOT,List.of(bag,bag),null));
        assertFalse(r.matches(ApplianceType.STOCKPOT,List.of(bag,bag),Key.of("minecraft:water_bucket")));
        assertFalse(r.matches(ApplianceType.STOCKPOT,List.of(bag),milk));
        assertFalse(r.matches(ApplianceType.STOCKPOT,List.of(bag,Key.of("test:fake_tea_bag")),milk));
    }
    @Test void comparesIngredientMultisetsAndRequiredLiquid() {
        Key onion=Key.of("test:onion"),beef=Key.of("minecraft:beef"),water=Key.of("minecraft:water_bucket");
        var recipe=new ExactFoodRecipe(Key.of("test:stew"),Key.of("test:dish"),ApplianceType.STOCKPOT,
                List.of(onion,beef,beef),List.of(water),Key.of("minecraft:bowl"),1,300,0);
        assertTrue(recipe.matches(ApplianceType.STOCKPOT,List.of(beef,onion,beef),water));
        assertFalse(recipe.matches(ApplianceType.STOCKPOT,List.of(beef,onion),water));
        assertFalse(recipe.matches(ApplianceType.STOCKPOT,List.of(beef,onion,beef,onion),water));
        assertFalse(recipe.matches(ApplianceType.STOCKPOT,List.of(beef,onion,beef),null));
        assertFalse(recipe.matches(ApplianceType.POT,List.of(beef,onion,beef),water));
    }
    @Test void indexPreservesPriorityLiquidAndStrictRecipesInTheTeaBucket() {
        Key milk = Key.of("minecraft:milk_bucket");
        Key a = Key.of("kaleidoscopecookery:barley_tea_bag");
        Key b = Key.of("kaleidoscopecookery:oolong_tea_bag");
        var strict = new ExactFoodRecipe(Key.of("test:strict"), Key.of("test:tea"), ApplianceType.STOCKPOT,
                List.of(a, b), List.of(milk), null, 1, 20, 0);
        var mixed = new ExactFoodRecipe(Key.of("test:any"), Key.of("kaleidoscopecookery:clay_pot_milk_tea"),
                ApplianceType.STOCKPOT, List.of(a, a), List.of(milk), null, 1, 20, 0);
        var index = new ExactRecipeIndex(List.of(strict, mixed));
        assertSame(strict, index.find(ApplianceType.STOCKPOT, List.of(b, a), milk));
        assertSame(mixed, index.find(ApplianceType.STOCKPOT, List.of(b, b), milk));
        assertNull(index.find(ApplianceType.STOCKPOT, List.of(b, a), null));
        assertNull(index.find(ApplianceType.POT, List.of(b, a), milk));
        assertNull(index.find(ApplianceType.STOCKPOT, List.of(), milk));
        assertSame(mixed, new ExactRecipeIndex(List.of(mixed, strict)).find(ApplianceType.STOCKPOT, List.of(a, b), milk));
    }

    @Test void indexedMatchAgreesWithMultisetReferenceAcrossSlotBoundary() {
        var random = new java.util.Random(197);
        var keys = List.of(Key.of("test:a"), Key.of("test:b"), Key.of("test:c"), Key.of("test:d"));
        for (int size : new int[]{1, 2, 6, 9, 63, 64, 65, 80}) {
            var recipeItems = new java.util.ArrayList<Key>();
            for (int i = 0; i < size; i++) recipeItems.add(keys.get(random.nextInt(keys.size())));
            var r = new ExactFoodRecipe(Key.of("test:recipe"), Key.of("test:out"), ApplianceType.POT,
                    recipeItems, List.of(), null, 1, 20, 3);
            var index = new ExactRecipeIndex(List.of(r));
            for (int run = 0; run < 40; run++) {
                var input = new java.util.ArrayList<>(recipeItems);
                java.util.Collections.shuffle(input, random);
                if (run % 2 == 0) input.set(0, keys.get(random.nextInt(keys.size())));
                boolean expected = keys.stream().allMatch(k ->
                        java.util.Collections.frequency(input, k) == java.util.Collections.frequency(recipeItems, k));
                assertEquals(expected, r.matches(ApplianceType.POT, input, null));
                assertEquals(expected, index.find(ApplianceType.POT, input, null) == r);
            }
        }
    }
}
