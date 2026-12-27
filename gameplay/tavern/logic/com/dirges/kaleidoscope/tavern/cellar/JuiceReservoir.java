package com.dirges.kaleidoscope.tavern.cellar;

/** One bucket, one fluid; Forge FluidTank accepts only the remaining capacity on the final press. */
public final class JuiceReservoir {
    private static final java.util.regex.Pattern FLUID_ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_/.-]+");
    public enum Result { FILLED, FULL, DIFFERENT_FLUID }
    private String fluid = "";
    private int amount;
    public String fluid() { return fluid; }
    public int amount() { return amount; }
    public void restore(String fluid, int amount) {
        if (amount < 0 || amount > 1000 || amount > 0 && !FLUID_ID.matcher(fluid).matches()) throw new IllegalArgumentException("Invalid pressing tub tank");
        this.amount = amount; this.fluid = amount == 0 ? "" : fluid;
    }
    public Result press(String fluid, int produced) {
        if (produced < 1 || produced > 1000 || !FLUID_ID.matcher(fluid).matches()) throw new IllegalArgumentException("Invalid pressing fluid recipe");
        if (amount > 0 && !this.fluid.equals(fluid)) return Result.DIFFERENT_FLUID;
        if (amount == 1000) return Result.FULL;
        this.fluid = fluid; amount = Math.min(1000, amount + produced); return Result.FILLED;
    }
    public boolean canExtract() { return amount == 1000; }
    public void drain(int amount) {
        if (!canExtract() || amount < 1 || amount > this.amount) throw new IllegalArgumentException("Pressing tub must be full before extraction");
        this.amount -= amount; if (this.amount == 0) fluid = "";
    }
    public static boolean canPress(double fallDistance, boolean tilted) { return !tilted && Double.isFinite(fallDistance) && fallDistance >= .5; }
}
