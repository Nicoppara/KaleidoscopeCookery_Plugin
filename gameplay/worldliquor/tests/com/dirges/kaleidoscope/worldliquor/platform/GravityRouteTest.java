package com.dirges.kaleidoscope.worldliquor.platform;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

class GravityRouteTest {
    @Test void onlyRegisteredPlayersHaveTheirMotionInverted() {
        var player = UUID.randomUUID();
        ReverseGravityBridge.handlers.put(player, (actor, stage) -> true);
        try {
            ReverseGravityBridge.active.set(true);
            assertEquals(-0.5, ReverseGravityBridge.jump(player, this, 0.5));
            assertEquals(0.5, ReverseGravityBridge.jump(UUID.randomUUID(), this, 0.5));
            assertEquals(0.5, ReverseGravityBridge.nativeY(-0.5, this, player));
            ReverseGravityBridge.active.set(false);
            assertEquals(0.5, ReverseGravityBridge.jump(player, this, 0.5));
        } finally {
            ReverseGravityBridge.active.set(false);
            ReverseGravityBridge.handlers.remove(player);
        }
    }
}
