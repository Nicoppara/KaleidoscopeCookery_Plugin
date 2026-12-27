package com.dirges.kaleidoscope.grilling.recipe;

import com.dirges.kaleidoscope.grilling.pantry.OilPressProcess;
import com.dirges.kaleidoscope.grilling.grill.GrillProcess;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CookingProcessTest {
    @Test void fourFlipsCookAndExtinguishingPausesBurningButNotCooldown() {
        var grill = new GrillProcess();
        assertTrue(grill.oil());
        for (int flip = 0; flip < 4; flip++) {
            assertTrue(grill.flip());
            assertFalse(grill.flip());
            for (int tick = 0; tick < 20; tick++) grill.tick(false);
            assertEquals(0, grill.age);
        }
        assertEquals(2, grill.phase);
        assertFalse(grill.flip());
        for (int tick = 0; tick < 799; tick++) grill.tick();
        assertEquals(2, grill.phase);
        grill.tick();
        assertEquals(3, grill.phase);
        for (int tick = 0; tick < 399; tick++) grill.tick();
        assertFalse(grill.ashes());
        grill.tick();
        assertTrue(grill.ashes());
    }

    @Test void unbrushedFoodAlsoBurnsOnALitGrill() {
        var grill = new GrillProcess();
        for (int tick = 0; tick < 800; tick++) grill.tick();
        assertEquals(3, grill.phase);
    }

    @Test void pressImpactsLandAtSixTicksAndFinishTenTicksLater() {
        var press = new OilPressProcess();
        var player = UUID.randomUUID();
        assertTrue(press.press(player, 100, 16, 4));
        assertFalse(press.press(player, 101, 16, 4));
        for (int tick = 0; tick < 5; tick++) {
            assertFalse(press.advance());
            assertTrue(press.impacts(4).isEmpty());
        }
        assertFalse(press.advance());
        assertEquals(java.util.List.of(player), press.impacts(4));
        assertEquals(16, press.progress);
        for (int tick = 0; tick < 9; tick++) assertFalse(press.advance());
        assertTrue(press.advance());
        press.noContainer();
        assertFalse(press.needsTick());
        assertFalse(press.addProgress(1, 4));
        assertEquals(15, press.progress);
    }

    @Test void pendingImpactCannotConsumeAnIncompleteBatch() {
        var press = new OilPressProcess();
        assertTrue(press.press(UUID.randomUUID(), 100, 16, 4));
        for (int tick = 0; tick < 6; tick++) press.advance();
        assertTrue(press.impacts(3).isEmpty());
        assertEquals(0, press.progress);
    }
}
