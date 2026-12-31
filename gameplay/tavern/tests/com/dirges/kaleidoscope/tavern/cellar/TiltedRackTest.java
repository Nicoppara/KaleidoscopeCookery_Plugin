package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.interior.SofaRules;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TiltedRackTest {
    @Test void eachBottleIsSelectableFromItsRenderedPosition() {
        assertEquals(3, TiltedLayout.SLOTS);
        for (float yaw : new float[]{0, 90, 180, 270, -90}) {
            var facing = SofaRules.furnitureFacing(yaw);
            for (int slot = 0; slot < 3; slot++) {
                var bottle = TiltedLayout.bottle(facing, slot);
                assertEquals(slot, TiltedLayout.slot(facing, bottle.x(), bottle.z()));
            }
        }
    }
}
