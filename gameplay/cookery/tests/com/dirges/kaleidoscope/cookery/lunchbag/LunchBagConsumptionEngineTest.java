package com.dirges.kaleidoscope.cookery.lunchbag;

import java.util.List;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.dirges.kaleidoscope.cookery.lunchbag.LunchBagConsumptionEngine.Bag.*;
import static com.dirges.kaleidoscope.cookery.lunchbag.LunchBagConsumptionEngine.Serving.*;

class LunchBagConsumptionEngineTest extends LunchBagConsumptionEngine<LunchBagConsumptionEngine.Serving> {
    int missing = 2, meals, drinks;
    boolean retained, cancelled;

    protected boolean full() { return missing <= 0; }
    protected Serving select(Serving stack, boolean full) { return full && stack == FOOD ? SKIP : stack; }
    protected boolean remaining(Serving stack) { return retained; }
    protected boolean consumeOne(Serving stack) {
        if (cancelled) return false;
        if (stack == POTION) drinks++;
        else {
            meals++;
            if (!retained) missing--;
        }
        return true;
    }

    @Test void tenStacksStopAtFullEvenWhenTheFirstRunsOut() {
        consume(Collections.nCopies(10, FOOD), VOID);
        assertEquals(2, meals);
    }
    @Test void fullCookeryOnlyDrinksOne() {
        missing = 0;
        consume(List.of(FOOD, POTION, POTION), COOKERY);
        assertEquals(1, drinks);
        assertEquals(0, meals);
    }
    @Test void hungryCookeryContinuesAfterPotionUntilFull() {
        consume(List.of(FOOD, POTION, FOOD, POTION), COOKERY);
        assertEquals(1, drinks);
        assertEquals(2, meals);
    }
    @Test void voidPotionEndsUseEvenWhenHungry() {
        consume(List.of(POTION, FOOD, POTION), VOID);
        assertEquals(1, drinks);
        assertEquals(0, meals);
    }
    @Test void zeroNutritionEndsVoidUse() {
        retained = true;
        consume(List.of(SINGLE, FOOD), VOID);
        assertEquals(1, meals);
    }
    @Test void cancelledServingEndsUse() {
        cancelled = true;
        consume(List.of(FOOD, POTION), VOID);
        assertEquals(0, meals + drinks);
    }
    @Test void retainedFoodWithBlockedHungerGainIsBounded() {
        retained = true;
        consume(List.of(FOOD, FOOD), VOID);
        assertEquals(64, meals);
    }
}
