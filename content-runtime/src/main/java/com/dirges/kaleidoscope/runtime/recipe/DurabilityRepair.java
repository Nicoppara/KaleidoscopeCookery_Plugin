package com.dirges.kaleidoscope.runtime.recipe;

/**
 * Pure repair/rule math helpers shared by addons.
 */
public final class DurabilityRepair {
    private DurabilityRepair() { }

    /** These CE items use the damage bar as a contents gauge, not equipment durability. */
    public static boolean tracksContents(String id) {
        return switch (id) {
            case "kaleidoscopecookery:oil_pot", "kaleidoscope_grilling:oil_pot",
                 "kaleidoscope_grilling:special_seasoning" -> true;
            default -> false;
        };
    }

    public static int repairedDamage(int maximum, int damage, int percentage, int flat) {
        if (maximum < 1 || damage < 0 || damage > maximum
                || percentage < 1 || percentage > 100 || flat < 1 || flat > 1000) {
            throw new IllegalArgumentException("Invalid repair parameters");
        }
        if (damage <= flat) return 0;
        long scaled = (long) maximum * percentage;
        // Preserve the original float rounding for ordinary items.
        long proportional = scaled <= Integer.MAX_VALUE ? (long) (scaled / 100.0f) : scaled / 100;
        return (int) Math.max(0L, damage - flat - proportional);
    }
}
