package com.dirges.kaleidoscope.grilling.oil;

final class OilLevels {
    private OilLevels() {}

    // 0 is a source, 1..7 are streams and 8..15 are falling oil.
    static boolean canFill(int level) {
        return level > 0 && level < 16;
    }
}
