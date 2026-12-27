package com.dirges.kaleidoscope.grilling.pantry;

public final class PantryFluidTank {
    private static final java.util.regex.Pattern FLUID_ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    public static final int CAPACITY = 8000;
    private String fluid = "";
    private int amount;
    public String fluid() { return fluid; }
    public int amount() { return amount; }
    public static void validate(String fluid) {
        if (fluid.length() > 256 || !FLUID_ID.matcher(fluid).matches()) throw new IllegalArgumentException("Invalid vat fluid ID");
    }
    public int fill(String fluid, int quantity, boolean simulate) {
        validate(fluid);
        if (quantity <= 0 || amount > 0 && !this.fluid.equals(fluid)) return 0;
        int inserted = Math.min(quantity, CAPACITY - amount);
        if (!simulate && inserted > 0) { this.fluid = fluid; amount += inserted; }
        return inserted;
    }
    public int drain(String fluid, int quantity, boolean simulate) {
        if (quantity <= 0 || !this.fluid.equals(fluid)) return 0;
        int removed = Math.min(quantity, amount);
        if (!simulate) { amount -= removed; if (amount == 0) this.fluid = ""; }
        return removed;
    }
    public void restore(String fluid, int amount) {
        if (amount < 0 || amount > CAPACITY || amount > 0 && fluid.isEmpty()) throw new IllegalArgumentException("Invalid vat contents");
        if (amount > 0) validate(fluid);
        this.fluid = amount == 0 ? "" : fluid; this.amount = amount;
    }
    public int level() { return amount == 0 ? 0 : (amount * 4 + CAPACITY - 1) / CAPACITY; }
    public float height() { return (2 + level() * 3) / 16f + .001f; }
    public static int oilPotBuckets(int millibuckets, int points) { return Math.max(0, Math.min(millibuckets / 1000, (64 - points) / 8)); }
}
