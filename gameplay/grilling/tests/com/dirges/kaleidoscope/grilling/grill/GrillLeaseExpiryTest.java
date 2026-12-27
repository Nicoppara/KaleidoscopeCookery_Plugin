package com.dirges.kaleidoscope.grilling.grill;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

class GrillLeaseExpiryTest {
    @Test void delayedHeartbeatCannotReviveExpiredOwner() {
        var lease = new GrillAccessLease();
        var owner = UUID.randomUUID();
        assertTrue(lease.acquire(owner, 0));
        assertTrue(lease.heartbeat(owner, 200));
        assertFalse(lease.heartbeat(owner, 401));
        assertNull(lease.owner);
        assertTrue(lease.acquire(owner, 402));
        assertTrue(lease.force(403));
        assertFalse(lease.acquire(owner, 1002));
        assertTrue(lease.acquire(owner, 1003));
    }
}
