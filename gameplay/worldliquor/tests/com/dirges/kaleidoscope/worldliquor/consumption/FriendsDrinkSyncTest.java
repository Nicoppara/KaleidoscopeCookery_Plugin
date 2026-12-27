package com.dirges.kaleidoscope.worldliquor.consumption;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class FriendsDrinkSyncTest {
    @Test void exactSphereIsInclusiveAndDimensionScoped() {
        var world = new UUID(1,2);
        var target = new FriendsDrinkSync.Source(world,-16,63,20,123,400,0);
        assertTrue(target.visible(world,-16,63,20));
        assertTrue(target.visible(world,48,63,20));
        assertFalse(target.visible(world,48,63.001,20));
        assertFalse(target.visible(world,-16,63,-44.001));
        assertFalse(target.visible(new UUID(3,4),-16,63,20));
    }
}
