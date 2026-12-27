package com.dirges.kaleidoscope.grilling.orchard;

public final class CropGrowthRate {
    private CropGrowthRate() { }

    /** Soil: -1 means no farmland, 0 dry, positive hydrated; both grids are 3 by 3. */
    public static int growthBound(int[] soil, boolean[] sameCrop) {
        if (soil.length != 9 || sameCrop.length != 9) throw new IllegalArgumentException("Expected 3x3 crop grids");
        // In quarter units the centre soil contributes four times as much as a neighbour.
        int quarters = 4;
        for (int i = 0; i < 9; i++) {
            if (soil[i] < 0) continue;
            int fertility = soil[i] == 0 ? 1 : 3;
            quarters += i == 4 ? 4 * fertility : fertility;
        }
        boolean crowded = sameCrop[0] || sameCrop[2] || sameCrop[6] || sameCrop[8]
                || (sameCrop[1] || sameCrop[7]) && (sameCrop[3] || sameCrop[5]);
        return (crowded ? 200 : 100) / quarters + 1;
    }
}
