package com.dirges.kaleidoscope.tavern.block.entity;

import com.dirges.kaleidoscope.tavern.cellar.BarrelFermentation;
import com.dirges.kaleidoscope.tavern.cellar.BarrelRecipe;
import com.dirges.kaleidoscope.tavern.cellar.JuiceReservoir;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FermentationRulesTest {
    @Test void openBarrelsDoNotFermentAndUpgradeOnTheFollowingCheck() {
        var brew = new BarrelFermentation();
        assertFalse(brew.start(100));
        brew.open = false;
        assertTrue(brew.start(100));
        assertFalse(brew.openLid());
        assertTrue(brew.check());
        assertEquals(3, brew.remaining);
        assertTrue(brew.check());
        assertEquals(1, brew.quality);
        assertTrue(brew.check());
        assertEquals(2, brew.quality);
        assertEquals(200, brew.remaining);
    }

    @Test void highestQualityStopsAndAnEmptyBarrelCanStartANewBatch() {
        var brew = new BarrelFermentation();
        brew.open = false;
        assertTrue(brew.start(1));
        for (int check = 0; check < 10; check++) brew.check();
        assertEquals(6, brew.quality);
        assertEquals(-1, brew.remaining);
        assertFalse(brew.check());
        brew.reset();
        assertTrue(brew.openLid());
        brew.open = false;
        assertTrue(brew.start(2400));
    }

    @Test void yieldUsesTheSmallestIngredientStackOrSixteenForJuiceOnly() {
        assertEquals(16, BarrelRecipe.yield(List.of()));
        assertEquals(3, BarrelRecipe.yield(List.of(16, 3, 8, 12)));
        assertEquals(16, BarrelRecipe.yield(List.of(64)));
    }

    @Test void finalPressUsesRemainingCapacityAndRejectsMixingFluids() {
        var tank = new JuiceReservoir();
        tank.restore("kaleidoscope_tavern:grape_juice", 950);
        assertEquals(JuiceReservoir.Result.DIFFERENT_FLUID, tank.press("kaleidoscope_tavern:ice_grape_juice", 125));
        assertEquals(950, tank.amount());
        assertEquals(JuiceReservoir.Result.FILLED, tank.press("kaleidoscope_tavern:grape_juice", 125));
        assertEquals(1000, tank.amount());
        assertEquals(JuiceReservoir.Result.FULL, tank.press("kaleidoscope_tavern:grape_juice", 125));
        assertFalse(JuiceReservoir.canPress(.49, false));
        assertFalse(JuiceReservoir.canPress(1, true));
        assertTrue(JuiceReservoir.canPress(.5, false));
    }
}
