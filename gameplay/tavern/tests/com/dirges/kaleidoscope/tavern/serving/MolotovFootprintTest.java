package com.dirges.kaleidoscope.tavern.serving;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

class MolotovFootprintTest {
    @Test void preservesOrderAndRandomConsumption() {
        var baseline = new Random(23);
        var actual = new Random(23);
        var expected = new ArrayList<MolotovTrajectory.Column>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            double radius = Math.sqrt(x*x + z*z);
            if (radius <= 3 || baseline.nextDouble() < (1f - (float)(radius - 3) / 2f) * .6f)
                expected.add(new MolotovTrajectory.Column(x, z));
        }
        assertEquals(expected, MolotovTrajectory.columns(actual::nextDouble));
        assertEquals(baseline.nextLong(), actual.nextLong());
    }
}
