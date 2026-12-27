package com.dirges.kaleidoscope.cookery.stations;

import java.util.HashMap;
import java.util.Map;

/** Each tray slot keeps its own progress and the direction of its last completed recipe. */
final class BambooTrayRules {
    static final int STEP = 19;
    static final int DRYING = 1, WETTING = 2;
    record Recipe(int direction, String result) {
        int duration() { return direction == WETTING ? 900 : 1800; }
    }

    private static final Map<String, Recipe> RECIPES = recipes();

    private static Map<String, Recipe> recipes() {
        var map = new HashMap<String, Recipe>();
        pair(map, "kaleidoscopecookery:fresh_tea_leaves", "kaleidoscopecookery:dried_tea_leaves");
        pair(map, "minecraft:kelp", "minecraft:dried_kelp");
        pair(map, "minecraft:mud", "minecraft:clay");
        pair(map, "minecraft:rotten_flesh", "minecraft:leather");
        pair(map, "minecraft:wet_sponge", "minecraft:sponge");
        map.put("minecraft:dirt", new Recipe(WETTING, "minecraft:mud"));
        map.put("minecraft:copper_block", new Recipe(WETTING, "minecraft:oxidized_copper"));
        for (String color : "white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black".split(" ")) {
            String concrete = "minecraft:" + color + "_concrete";
            map.put(concrete + "_powder", new Recipe(WETTING, concrete));
        }
        return Map.copyOf(map);
    }

    private static void pair(Map<String, Recipe> map, String wet, String dry) {
        map.put(wet, new Recipe(DRYING, dry));
        map.put(dry, new Recipe(WETTING, wet));
    }

    static Recipe recipe(String id) { return RECIPES.get(id); }
    static int slot(double x, double z) { return (x >= .5 ? 1 : 0) + (z >= .5 ? 2 : 0); }
    static int next(int ticks, int completed, int direction, Recipe recipe) {
        if (direction == 0 || completed == direction) return ticks;
        if (recipe == null || recipe.direction != direction) return 0;
        return Math.min(recipe.duration(), (completed == 0 ? ticks : 0) + STEP);
    }
}
