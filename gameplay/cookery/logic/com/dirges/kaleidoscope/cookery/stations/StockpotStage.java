package com.dirges.kaleidoscope.cookery.stations;

public enum StockpotStage {
    PUT_SOUP_BASE,
    PUT_INGREDIENT,
    COOKING,
    FINISHED;

    public static StockpotStage fromOrdinal(int ordinal) {
        StockpotStage[] values = values();
        if (ordinal >= 0 && ordinal < values.length) {
            return values[ordinal];
        }
        return PUT_SOUP_BASE;
    }
}
