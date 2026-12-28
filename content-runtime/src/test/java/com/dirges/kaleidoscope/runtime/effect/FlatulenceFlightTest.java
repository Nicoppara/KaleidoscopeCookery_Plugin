package com.dirges.kaleidoscope.runtime.effect;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FlatulenceFlightTest {
    @Test void checksOnlyOnBoostAndAwardsEachThresholdOnce(){
        var original = new FlatulenceFlight.Boost(3.9, .75);
        var events=new java.util.ArrayList<String>();
        var flight=new FlatulenceFlight.Progress(65);
        assertEquals(.75,flight.boost(0,true,10,65,original));
        assertEquals(0,events.size());
        assertEquals(1.4066,flight.boost(0,false,11,65.75,original),.00001);
        for(double y:new double[]{165,164,165,365,1065,3065})
            flight.check(y, java.util.List<String>::add,events);
        assertEquals(java.util.List.of("nitrogen_100","nitrogen_300","nitrogen_1000","nitrogen_3000"),events);
        assertEquals(.75,flight.boost(0,false,100,3065,original));
    }
    @Test void reloadChangesBoostOnExistingFlight() {
        var flight = new FlatulenceFlight.Progress(65);
        assertEquals(.18, flight.boost(0,true,1,65,new FlatulenceFlight.Boost(1.2,.18)));
        assertEquals(.25, flight.boost(.2,false,2,65.18,new FlatulenceFlight.Boost(.25,.1)));
    }
    @Test void upstreamDistanceAndLocationBoundaries(){
        assertEquals(0, FlatulenceFlight.reached(-61,3000));
        assertEquals(0, FlatulenceFlight.reached(-60,39.99));
        assertEquals(1, FlatulenceFlight.reached(-60,40));
        assertEquals(3, FlatulenceFlight.reached(20,320));
        assertEquals(2, FlatulenceFlight.reached(200,500));
        assertEquals(4, FlatulenceFlight.reached(200,1200));
        assertEquals(8, FlatulenceFlight.reached(200,3200));
        assertEquals(0, FlatulenceFlight.reached(200,3200.01));
        assertEquals(1, FlatulenceFlight.reached(180,80));
    }
}
