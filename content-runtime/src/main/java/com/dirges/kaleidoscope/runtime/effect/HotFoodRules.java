package com.dirges.kaleidoscope.runtime.effect;

/** The source scales actual gains, excluding unchanged or decaying effects and saturation. */
public final class HotFoodRules {
    private HotFoodRules() { }
    public static int duration(int before, int after) {
        return after <= before ? after : (int) Math.min(Integer.MAX_VALUE, (long) before + ((long) after - before) * 2);
    }
    public static float saturation(float before, float after, int food, int percent) {
        float gain = Math.max(0, after - before);
        return gain <= 0 || percent <= 100 ? after : Math.min(food, after + gain * (Math.clamp(percent, 100, 200) / 100f - 1));
    }
    public static long averageHeat(long target, int count, long source, int moved) {
        if (target < 0 || source < 0 || count < 1 || moved < 1) throw new IllegalArgumentException("Invalid heat merge quantities");
        long total = (long) count + moved;
        try { return Math.addExact(Math.multiplyExact(target, count), Math.multiplyExact(source, moved)) / total; }
        catch (ArithmeticException largeTimestamp) {
            return java.math.BigInteger.valueOf(target).multiply(java.math.BigInteger.valueOf(count))
                    .add(java.math.BigInteger.valueOf(source).multiply(java.math.BigInteger.valueOf(moved)))
                    .divide(java.math.BigInteger.valueOf(total)).longValueExact();
        }
    }
}
