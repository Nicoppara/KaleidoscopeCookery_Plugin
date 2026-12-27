package com.dirges.kaleidoscope.grilling.orchard;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoilGrowthTest {
    @Test void allSoilGrids() {
        int[] soil = new int[9];
        boolean[] nearby = new boolean[9];
        for (int code = 0; code < 19683; code++) {
            float speed = 1;
            int value = code;
            for (int i = 0; i < 9; i++) {
                soil[i] = value % 3 - 1;
                value /= 3;
                float gain = soil[i] < 0 ? 0 : soil[i] == 0 ? 1 : 3;
                speed += i == 4 ? gain : gain / 4;
            }
            nearby[0] = false;
            assertEquals((int)(25 / speed) + 1, CropGrowthRate.growthBound(soil, nearby));
            nearby[0] = true;
            assertEquals((int)(50 / speed) + 1, CropGrowthRate.growthBound(soil, nearby));
        }
    }
}
