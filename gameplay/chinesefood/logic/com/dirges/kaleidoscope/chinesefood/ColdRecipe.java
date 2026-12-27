package com.dirges.kaleidoscope.chinesefood;

import java.util.Map;

/** The two compartments have separate inputs. One timer processes one entire stack. */
enum ColdRecipe {
    SNOW(true, "minecraft:water_bucket", "minecraft:powder_snow_bucket"),
    BUN(true, "kaleidoscopecookery:mantou", "kaleidoscope_twilight:frozen_bun"),
    TEA(true, "smc:ice_tea", "kaleidoscope_world_liquor:cool_tea"),
    PACK(false, "minecraft:ice", "minecraft:packed_ice"),
    BLUE(false, "minecraft:packed_ice", "minecraft:blue_ice");

    private static final Map<String,ColdRecipe> BY_INPUT = java.util.Arrays.stream(values())
            .collect(java.util.stream.Collectors.toUnmodifiableMap(r -> r.input, r -> r));
    final boolean upper;
    final String input;
    final String output;

    ColdRecipe(boolean upper, String input, String output) {
        this.upper = upper;
        this.input = input;
        this.output = output;
    }

    static ColdRecipe find(boolean upper, String input) {
        var recipe = BY_INPUT.get(input);
        return recipe != null && recipe.upper == upper ? recipe : null;
    }

    int ticks(int count) {
        if (count < 1) throw new IllegalArgumentException("Empty stack");
        return (upper ? 1200 : 1800) + 10 * (count - 1);
    }

    static int capacity(boolean upper) { return upper ? 36 : 54; }
}
