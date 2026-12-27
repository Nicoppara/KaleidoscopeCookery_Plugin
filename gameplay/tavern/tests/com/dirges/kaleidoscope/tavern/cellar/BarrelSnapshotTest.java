package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.mixology.BrewOrigin;
import com.dirges.kaleidoscope.tavern.mixology.MixologyRules;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BarrelSnapshotTest {
    @Test void pausedClockAndBatchSettingsSurviveUnload() {
        var first = new BarrelFermentation();
        first.seal("Brewer");
        assertFalse(first.tickLoaded(-2));
        int left = first.ticksToCheck();
        var resumed = new BarrelFermentation();
        resumed.restoreClock(left);
        for(int i=0;i<left-1;i++) assertFalse(resumed.tickLoaded(0));
        assertTrue(resumed.tickLoaded(0));
        assertEquals(97,resumed.ticksToCheck());
        resumed.rules = new BrewingSettings.Barrel(2000,2,11);
        resumed.seal("Brewer");
        assertTrue(resumed.start(11,365L*24000));
        assertEquals(new BrewOrigin("Brewer",2),resumed.origin);
        assertTrue(resumed.check());
        assertEquals(0,resumed.remaining);
        assertTrue(resumed.check());
        assertEquals(2,resumed.quality);
        assertFalse(resumed.accelerate());
        assertFalse(resumed.check());
        resumed.reset();
        assertEquals(BrewOrigin.UNKNOWN,resumed.origin);
        assertEquals(0,resumed.ticksToCheck());
        assertEquals("",new BrewOrigin("<red>name",0).brewer());
    }

    @Test void invalidIngredientsCarriersOrOutputsCannotTurnIntoVinegar() {
        var recipe = new BarrelRecipe("test:rum","test:fluid",List.of(Set.of("test:a"),Set.of("test:b")),
                Set.of("test:glass"),"test:drink",20);
        var ingredients = List.of("test:b","test:a");
        var map = Map.of(recipe.id(),recipe);
        for (String id : List.of("test:glass","test:drink","test:b")) {
            var unavailable = new BarrelRecipes.Snapshot(map,key->!id.equals(key));
            assertNull(unavailable.match("test:fluid",ingredients));
            assertTrue(unavailable.unavailable("test:fluid",ingredients));
            assertFalse(unavailable.unavailable("test:fluid",List.of("test:b","test:c")));
        }
        var active = new BarrelRecipes.Snapshot(map,key->true);
        assertEquals(recipe,active.match("test:fluid",ingredients));
        assertNull(active.match("test:fluid",List.of("test:b","test:c")));
        assertFalse(active.unavailable("test:fluid",List.of("test:b","test:c")));
        var unresolved = new BarrelRecipe("test:tag","test:fluid",List.of(Set.of(),Set.of("test:b")),
                Set.of("test:glass"),"test:drink",20);
        var view = new BarrelRecipes.Snapshot(Map.of(unresolved.id(),unresolved),key->true);
        assertTrue(view.unavailable("test:fluid",ingredients));
        assertFalse(view.unavailable("test:fluid",List.of("test:c","test:d")));
    }

    @Test void customWindowsRetainBoundariesAndCustomThresholds() {
        var shaker = new BrewingSettings.Shaker(1,2,5,10,15,20,25,2);
        assertEquals(1,shaker.requiredQuality(4));
        assertEquals(0,shaker.requiredQuality(0));
        assertEquals(5,shaker.requiredQuality(5));
        assertEquals(MixologyRules.Result.NONE, MixologyRules.result(4,shaker));
        assertEquals(MixologyRules.Result.MYSTERY, MixologyRules.result(5,shaker));
        assertEquals(MixologyRules.Result.SIGNATURE, MixologyRules.result(10,shaker));
        assertEquals(MixologyRules.Result.RECIPE, MixologyRules.result(15,shaker));
        assertEquals(MixologyRules.Result.MYSTERY, MixologyRules.result(20,shaker));
        assertEquals(111,shaker.hudTick(25));
        assertThrows(IllegalArgumentException.class,()->new BrewingSettings.Barrel(1500,4,10));
    }
}
