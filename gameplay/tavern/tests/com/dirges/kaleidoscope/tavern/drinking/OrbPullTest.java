package com.dirges.kaleidoscope.tavern.drinking;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OrbPullTest {
    @Test void coincidentAndBoundaryPositions() {
        assertEquals(new ExperienceSiphon.Pull(true, 0, 1.5, 0), ExperienceSiphon.pull(0,0,0,0,0,0));
        assertEquals(new ExperienceSiphon.Pull(true, 0, 0, 0), ExperienceSiphon.pull(0,0,0,0,.5,0));
        assertFalse(ExperienceSiphon.pull(0,0,0,1.5,0,0).touch());
    }
}
