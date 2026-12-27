package com.dirges.kaleidoscope.cookery.cooking;

// Quality affects batch yield only. Food properties stay on the original item.
public enum DishQuality {
    SUPERB(0.95, 3, "gold"),
    EXCELLENT(0.82, 2, "green"),
    STANDARD(0.55, 1, "white"),
    POOR(0.0, 1, "dark_gray");

    private final double minScore;
    private final int multiplier;
    private final String color;

    DishQuality(double minScore, int multiplier, String color) {
        this.minScore = minScore;
        this.multiplier = multiplier;
        this.color = color;
    }

    public int multiplier() { return multiplier; }

    static DishQuality evaluate(long seed, int recipeHash, int[] counts) {
        int total = 0;
        for (int count : counts) total += count;
        return evaluate(seed, recipeHash, counts, total);
    }

    static DishQuality evaluate(long seed, int recipeHash, int[] counts, int total) {
        if (counts.length == 0) return POOR;
        var random = new java.util.Random(seed * 31 + recipeHash);
        if (counts.length == 1) {
            int n = total;
            if (n <= 1) return POOR;
            if (n <= 1 + random.nextInt(2)) return STANDARD;
            return n <= 2 + random.nextInt(2) ? EXCELLENT : SUPERB;
        }
        int[] weights = new int[counts.length];
        for (int i = 0; i < weights.length; i++) {
            boolean tiered = weights.length <= 3;
            int base = tiered && i == 0 ? 2 : 1;
            weights[i] = base + random.nextInt(tiered && i < weights.length - 1 ? 3 : 2);
        }
        for (int i = weights.length; i > 1; i--) {
            int j = random.nextInt(i);
            int swap = weights[i-1];
            weights[i-1] = weights[j];
            weights[j] = swap;
        }
        double dot = 0, a = 0, b = 0;
        for (int i = 0; i < counts.length; i++) {
            dot += counts[i] * weights[i];
            a += counts[i] * counts[i];
            b += weights[i] * weights[i];
        }
        if (a == 0) return POOR;
        return of(Math.pow(dot / (Math.sqrt(a) * Math.sqrt(b)), 4) * (0.8 + 0.2 * total / 9.0));
    }

    public String color() {
        return color;
    }

    public String translationKey() {
        return "lore.kaleidoscopecookery.quality." + name().toLowerCase();
    }

    public static DishQuality of(double score) {
        for (DishQuality quality : values()) {
            if (score >= quality.minScore) {
                return quality;
            }
        }
        return POOR;
    }
}
