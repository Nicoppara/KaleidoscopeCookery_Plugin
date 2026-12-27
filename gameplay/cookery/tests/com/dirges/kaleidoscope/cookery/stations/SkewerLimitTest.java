package com.dirges.kaleidoscope.cookery.stations;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SkewerLimitTest {
    @Test void onlyCandiedSkewersCanBePlaced() {
        for (String prefix : new String[]{"","candied_"}) {
            for (String fruit : new String[]{"apple","chorus_fruit","glow_berry","sweet_berry","caterpillar"}) {
                String id=prefix+fruit+"_skewer";
                boolean large=fruit.equals("apple") || fruit.equals("chorus_fruit");
                assertEquals(prefix.isEmpty()?0:large?5:12,KitchenDevice.skewerLimit(id,false));
                assertEquals(prefix.isEmpty()?0:large?4:5,KitchenDevice.skewerLimit(id,true));
            }
        }
    }
}
