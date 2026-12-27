package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.cooking.CookingPlan;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PotStirTest {
    private static void set(PotController pot, String name, Object value) throws Exception {
        var field = PotController.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(pot, value);
    }

    @Test void cooldownAndCompletedWorkRejectBeforeInteractions() throws Exception {
        var pot = mock(PotController.class, CALLS_REAL_METHODS);
        set(pot, "ingredients", List.of("ingredient"));
        set(pot, "stage", PotStage.COOKING);
        var plan = mock(CookingPlan.class);
        when(plan.valid()).thenReturn(true);
        when(plan.workRequired()).thenReturn(3);
        set(pot, "cookingPlan", plan);
        set(pot, "stirFryCount", 1);
        set(pot, "stirAnimationTicks", 24);
        set(pot, "animating", true);
        for (int i=0; i<100; i++) assertEquals(PotController.StirResult.DENIED, pot.stirFry(true, null));
        set(pot, "stirAnimationTicks", 0);
        set(pot, "animating", false);
        set(pot, "stirFryCount", 3);
        assertEquals(PotController.StirResult.DENIED, pot.stirFry(true, null, null));
        set(pot, "stirFryCount", 2);
        set(pot, "handlingStir", true);
        assertEquals(PotController.StirResult.DENIED, pot.stirFry(true, null));
        verify(pot, never()).cookVerdict(anyBoolean(), any());
        set(pot, "handlingStir", false);
        assertEquals(PotController.StirResult.DENIED, pot.stirFry(false, null));
        verify(pot).cookVerdict(false, null);
    }
}
