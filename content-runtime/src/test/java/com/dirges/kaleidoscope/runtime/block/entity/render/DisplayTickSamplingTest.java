package com.dirges.kaleidoscope.runtime.block.entity.render;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DisplayTickSamplingTest {
    @Test void sparseAndDenseQueriesMatchTheFullBoundingBox() {
        var random = new Random(581L);
        for (int size : new int[]{0, 1, 8, 9, 64, 300}) {
            for (int trial = 0; trial < 100; trial++) {
                int x = random.nextInt(-256, 257), z = random.nextInt(-256, 257);
                var columns = new HashMap<Long, Integer>();
                for (int i = 0; i < size; i++) {
                    int cx = (x + random.nextInt(-112, 113)) >> 4;
                    int cz = (z + random.nextInt(-112, 113)) >> 4;
                    columns.put(DisplayTickSampling.chunk(cx, cz), i);
                }
                var expected = new HashSet<Long>();
                for (int cx = (x - 31) >> 4; cx <= (x + 31) >> 4; cx++)
                    for (int cz = (z - 31) >> 4; cz <= (z + 31) >> 4; cz++)
                        expected.add(DisplayTickSampling.chunk(cx, cz));
                expected.retainAll(columns.keySet());
                DisplayTickSampling.nearby(columns, x, z, (key, value) -> {
                    assertTrue(expected.remove(key));
                    assertEquals(columns.get(key), value);
                });
                assertTrue(expected.isEmpty());
            }
        }
    }
}
