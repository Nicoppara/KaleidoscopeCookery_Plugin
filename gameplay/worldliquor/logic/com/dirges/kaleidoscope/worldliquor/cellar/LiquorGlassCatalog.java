package com.dirges.kaleidoscope.worldliquor.cellar;

import java.util.Set;

/** Fixed GlasswareBlock rules for the original six glasses and the 1.2.0 highball. */
public final class LiquorGlassCatalog {
    private static final String HIGHBALL = "kaleidoscope_world_liquor:highball";
    private static final Set<String> ORIGINAL_GLASSES = Set.of(
            "kaleidoscope_world_liquor:around_the_world", "kaleidoscope_world_liquor:gin_tonic",
            "kaleidoscope_world_liquor:jerk", "kaleidoscope_world_liquor:long_island_iced_tea",
            "kaleidoscope_world_liquor:pine_colada", "kaleidoscope_world_liquor:shrimp_cocktail");

    private LiquorGlassCatalog() { }
    public static boolean isFixedSourceGlass(String id) { return HIGHBALL.equals(id) || ORIGINAL_GLASSES.contains(id); }
    public static int fixedSourceGlassCount() { return ORIGINAL_GLASSES.size() + 1; }

    /** Only highball may be absent in a pre-1.2.0 configuration. */
    public static boolean isCompleteGlassSet(Set<String> ids) {
        return ids.equals(ORIGINAL_GLASSES) || (ids.size() == fixedSourceGlassCount()
                && ids.contains(HIGHBALL) && ids.containsAll(ORIGINAL_GLASSES));
    }

    public static String carrier(boolean waterlogged) {
        return waterlogged ? "minecraft:oxidized_copper_grate[waterlogged=true]"
                : "minecraft:oxidized_copper_grate[waterlogged=false]";
    }

    /** The original empty-hand use sets AIR; breaking and shattering still preserve native fluid. */
    public static boolean retainWater(String id, boolean waterlogged, boolean manualPickup) {
        return waterlogged && !(manualPickup && isFixedSourceGlass(id));
    }
}
