package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.tavern.vineyard.GrapeData.Strain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GrapeInheritanceTest {
    @Test void fruitFollowsItsOwnSupport(){
        assertEquals(Strain.GOLD,Strain.NORMAL.inherited(Strain.GOLD));
        assertEquals(Strain.ICE,Strain.NORMAL.inherited(Strain.ICE));
        assertEquals(Strain.NORMAL,Strain.GOLD.inherited(Strain.NORMAL));
        assertEquals(Strain.GOLD,Strain.GOLD.inherited(Strain.NONE));
    }
}
