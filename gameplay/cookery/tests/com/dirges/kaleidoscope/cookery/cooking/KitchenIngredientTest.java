package com.dirges.kaleidoscope.cookery.cooking;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KitchenIngredientTest {
    private static final Key GREEN = Key.of("test:green"), RED = Key.of("test:red"), SEED = Key.of("test:seed");
    private static final Key WATER = Key.of("minecraft:water_bucket");
    private static ExactFoodRecipe recipe(String id, List<Set<Key>> slots) {
        return new ExactFoodRecipe(Key.of("test:" + id), RED, ApplianceType.STOCKPOT,
                slots.stream().map(s -> s.iterator().next()).toList(), List.of(WATER), null, 1, 300, 0, slots);
    }

    @Test void proportionalMatchingUsesDistinctIngredientsAndOriginalOrder() {
        var definition = recipe("soup", List.of(Set.of(GREEN,RED), Set.of(SEED)));
        var recipes = new ProportionalRecipes(List.of(definition));
        for (long seed=0; seed<120; seed++) {
            var match = recipes.match(ApplianceType.STOCKPOT,List.of(SEED,RED,RED,RED),WATER,seed);
            int hash = "test".hashCode()*31 + "soup".hashCode();
            assertEquals(DishQuality.evaluate(seed, hash, new int[] {3,1}), match.quality());
            assertEquals(match.quality().multiplier(), match.portions());
        }
        assertNull(recipes.match(ApplianceType.STOCKPOT,List.of(SEED,GREEN,RED),WATER,0));
        assertNull(recipes.match(ApplianceType.STOCKPOT,List.of(SEED,RED),null,0));
    }

    @Test void cookingTimeAndStirsSurviveSerializationIndependently() {
        var plan = new CookingPlan(true, true, SEED, 3, 1, null,
                List.of(new CookingPlan.Output(RED, 9, List.of(), null)), List.of(), 200);
        assertEquals(plan, CookingPlan.load(plan.save()));
        assertEquals(200, plan.withWorkRequired(5).cookingTicks());
        var legacy = new CookingPlan(true, true, SEED, 3, 1, null, plan.outputs(), List.of());
        assertEquals(legacy, CookingPlan.load(legacy.save()));
    }

    @Test void tagsAreExpandedOnceAndMissingInputsNeverBecomeLiteralItems() {
        var calls = new AtomicInteger();
        var resolver = new KitchenIngredients(key -> {
            calls.incrementAndGet();
            return key.equals(Key.of("c:chili")) ? List.of(GREEN, RED) : List.of();
        }, key -> Set.of(GREEN, RED, SEED).contains(key));
        assertEquals(List.of(GREEN, RED, SEED), resolver.choices("#c:chili|test:seed|test:red|optional:absent"));
        assertEquals(List.of(RED, GREEN), resolver.choices("test:red|#c:chili"));
        assertEquals(1, calls.get());
        assertTrue(resolver.choices("#c:missing").isEmpty());
        assertTrue(resolver.choices("minecraft:air").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> resolver.choices("test:seed|"));
    }

    @Test void reservedSlotsAndPriorityAreIndependentOfInputOrder() {
        var broad = recipe("mixed", List.of(Set.of(RED, GREEN), Set.of(GREEN), Set.of(SEED)));
        var strict = recipe("fixed", List.of(Set.of(RED), Set.of(GREEN), Set.of(SEED)));
        var first = new ExactRecipeIndex(List.of(broad, strict));
        var second = new ExactRecipeIndex(List.of(strict, broad));
        var inputs = List.of(GREEN, SEED, RED);
        assertSame(broad, first.find(ApplianceType.STOCKPOT, inputs, WATER));
        assertSame(strict, second.find(ApplianceType.STOCKPOT, inputs, WATER));
        assertSame(broad, second.find(ApplianceType.STOCKPOT, List.of(GREEN, GREEN, SEED), WATER));
        assertNull(first.find(ApplianceType.STOCKPOT, List.of(RED, RED, SEED), WATER));
        assertNull(first.find(ApplianceType.STOCKPOT, inputs, null));
        assertNull(first.find(ApplianceType.POT, inputs, WATER));
        assertNull(first.find(ApplianceType.STOCKPOT, List.of(RED, SEED), WATER));
        assertNull(first.find(ApplianceType.STOCKPOT, List.of(GREEN, GREEN, RED, SEED), WATER));
    }

    @Test void overlappingAndRepeatedInputsMatchExhaustiveAllocation() {
        var random = new Random(887432);
        var items = List.of(RED, GREEN, SEED);
        for (int count = 1; count <= 7; count++) {
            for (int i = 0; i < 250; i++) {
                var slots = new ArrayList<Set<Key>>();
                var inputs = new ArrayList<Key>();
                for (int j = 0; j < count; j++) {
                    var slot = new HashSet<Key>();
                    while (slot.isEmpty()) for (Key item : items) if (random.nextBoolean()) slot.add(item);
                    slots.add(slot);
                    inputs.add(items.get(random.nextInt(items.size())));
                }
                var dish = recipe("dynamic", slots);
                var index = new ExactRecipeIndex(List.of(dish));
                assertEquals(bruteForce(slots, inputs, 0, 0), index.find(ApplianceType.STOCKPOT, inputs, WATER) == dish);
            }
        }
    }

    private static boolean bruteForce(List<Set<Key>> slots, List<Key> inputs, int used, int pos) {
        if (pos == slots.size()) return true;
        for (int i = 0; i < slots.size(); i++) {
            if ((used & 1 << i) != 0 || !slots.get(pos).contains(inputs.get(i))) continue;
            if (bruteForce(slots, inputs, used | 1 << i, pos + 1)) return true;
        }
        return false;
    }
}
