package com.dirges.kaleidoscope.tavern.vineyard;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.dirges.kaleidoscope.tavern.vineyard.GrapeData.Strain.*;

class GrapeHarvestTest {
    @Test void repeatedClicksRequireRegrowth() throws Exception {
        var fruit = org.mockito.Mockito.mock(GrapeData.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        for (String key : java.util.List.of("fruit","loaded")) {
            var field = GrapeData.class.getDeclaredField(key);
            field.setAccessible(true);
            field.setBoolean(fruit,true);
        }
        var strain = GrapeData.class.getDeclaredField("strain");
        strain.setAccessible(true);
        strain.set(fruit,GOLD);
        var age = GrapeData.class.getDeclaredField("age");
        age.setAccessible(true);
        age.setInt(fruit,5);
        // Skip the display refresh which needs a live CraftEngine world.
        org.mockito.Mockito.doAnswer(call -> {
            age.setInt(fruit,call.getArgument(0,Integer.class));
            return null;
        }).when(fruit).age(org.mockito.Mockito.anyInt());
        assertTrue(fruit.harvestOnce());
        assertEquals(0,fruit.age());
        for(int i=0;i<64;i++) assertFalse(fruit.harvestOnce());
        assertEquals(GOLD,fruit.strain());
        fruit.age(5);
        assertTrue(fruit.harvestOnce());
    }

    @Test void onlyMatureLoadedFruitCanBePicked() {
        for (var strain : java.util.List.of(NORMAL, ICE, GOLD)) {
            assertTrue(GrapeData.canHarvest(true,true,5,strain));
            for (int age=0;age<5;age++) assertFalse(GrapeData.canHarvest(true,true,age,strain));
            assertFalse(GrapeData.canHarvest(false,true,5,strain));
            assertFalse(GrapeData.canHarvest(true,false,5,strain));
        }
        assertFalse(GrapeData.canHarvest(true,true,5,NONE));
    }
}
