package com.dirges.kaleidoscope.cookery.stations;

import static com.dirges.kaleidoscope.cookery.stations.BambooTrayRules.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class BambooTrayRulesTest {
    @Test void slotsAreQuadrantsFromNorthWest() {
        assertEquals(0, slot(.49,.49));
        assertEquals(1, slot(.5,.49));
        assertEquals(2, slot(.49,.5));
        assertEquals(3, slot(.5,.5));
    }
    @Test void weatherSwitchesAndCompletedProducts() {
        var mud = recipe("minecraft:mud");
        var clay = recipe("minecraft:clay");
        int ticks = 0;
        for (int i=0; i<94; i++) ticks = next(ticks,0,DRYING,mud);
        assertEquals(1786,ticks);
        assertEquals(1786,next(ticks,0,0,mud));
        assertEquals(0,next(ticks,0,WETTING,mud));
        assertEquals(1800,next(ticks,0,DRYING,mud));
        assertEquals(1800,next(1800,DRYING,DRYING,clay));
        assertEquals(19,next(1800,DRYING,WETTING,clay));
        assertEquals(900,next(893,0,WETTING,clay));
        assertEquals(0,next(900,WETTING,DRYING,null));
        assertEquals("minecraft:clay",mud.result());
        assertEquals("minecraft:mud",clay.result());
    }
    @Test void allConcreteColorsAndDryingPairs() {
        for (String dye : "red green blue white light_gray yellow light_blue purple cyan magenta gray brown lime orange pink black".split(" ")) {
            var id = "minecraft:"+dye+"_concrete";
            assertEquals(id, recipe(id+"_powder").result());
            assertNull(recipe(id));
        }
        for (String id : new String[]{"minecraft:kelp","minecraft:wet_sponge","minecraft:rotten_flesh",
                "minecraft:mud","kaleidoscopecookery:fresh_tea_leaves"}) {
            assertEquals(1800,recipe(id).duration());
            assertEquals(id,recipe(recipe(id).result()).result());
        }
        assertEquals("minecraft:oxidized_copper", recipe("minecraft:copper_block").result());
        assertEquals("minecraft:mud",recipe("minecraft:dirt").result());
    }
}
