package com.dirges.kaleidoscope.grilling.pantry;

import java.util.List;
import java.util.regex.Pattern;

/** Pot reset clears seasoning; the upstream stockpot deliberately retains it between batches. */
public final class PotSeasonings {
    private static final Pattern SEASONING_ID = Pattern.compile("[a-z0-9_]+:[a-z0-9_./-]+");
    private String oil = "";
    private List<String> seasoning = List.of();
    public String oil() { return oil; }
    public List<String> seasoning() { return seasoning; }
    public void oil(String value) {
        if (!value.equals("default")) OilPotState.Type.of(value);
        oil = value;
    }
    public void seasoning(List<String> values) {
        if (values.size() > SeasoningModifiers.CAPACITY)
            throw new IllegalArgumentException("Invalid saved cookery seasoning");
        for (String value : values) {
            if (!SEASONING_ID.matcher(value).matches())
                throw new IllegalArgumentException("Invalid saved cookery seasoning");
        }
        seasoning = List.copyOf(values);
    }
    public void resetPot() { oil = ""; seasoning = List.of(); }
    public static long bucketHeat(long expiry) { return expiry - Math.floorMod(expiry, 100); }
}
