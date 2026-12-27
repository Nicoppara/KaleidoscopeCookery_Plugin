package com.dirges.kaleidoscope.worldliquor.freezer;

import java.util.Set;

/** No world access: capacity, batch progress and virtual output ownership. */
public final class FreezerState {
    public record Batch(String recipe, String result, int count, int ticks, String texture, Set<String> carriers) {
        public Batch {
            carriers = Set.copyOf(carriers);
            if (recipe.isBlank() || result.isBlank() || texture.isBlank() || count < 1 || count > 64 || ticks < 1)
                throw new IllegalArgumentException("Invalid frozen freezer batch");
        }
    }
    private static final int CAPACITY = 1000;
    private String fluid = "";
    private int amount;

    // A batch owns either the clock or the output, never both. Retain the finished
    // recipe at zero so a failed extraction can restore its count.
    private Batch batch;
    private enum Phase { IDLE, FREEZING, READY }
    private Phase phase = Phase.IDLE;
    private int units;

    public String fluid() { return fluid; }
    public int amount() { return amount; }
    public Batch batch() { return batch; }
    public int remaining() { return working() ? units : 0; }
    public int output() { return hasOutput() ? units : 0; }
    public boolean hasOutput() { return phase == Phase.READY; }
    public boolean working() { return phase == Phase.FREEZING; }
    public boolean mutable() { return phase == Phase.IDLE; }

    private void tank(String type, int volume) {
        amount = volume;
        fluid = volume == 0 ? "" : type;
    }

    public int fill(String type, int offered, boolean simulate) {
        if (type.isBlank() || offered < 0) throw new IllegalArgumentException("Invalid freezer fluid transfer");
        if (!mutable() || (amount != 0 && !fluid.equals(type))) return 0;
        int delta = Math.min(CAPACITY - amount, offered);
        if (!simulate) tank(type, amount + delta);
        return delta;
    }

    public int drain(int requested, boolean simulate) {
        if (requested < 0) throw new IllegalArgumentException("Negative freezer fluid transfer");
        if (!mutable()) return 0;
        int delta = Math.min(amount, requested);
        if (!simulate) tank(fluid, amount - delta);
        return delta;
    }

    public boolean begin(FreezerRecipe recipe) {
        if (!mutable() || amount < recipe.amount() || !fluid.equals(recipe.fluid())) return false;
        Batch next = recipe.batch(); // Validate the snapshot before consuming fluid.
        tank(fluid, amount - recipe.amount());
        batch = next;
        units = next.ticks();
        phase = Phase.FREEZING;
        return true;
    }

    public boolean tick() {
        if (!working() || --units != 0) return false;
        publish(batch.count());
        return true;
    }

    private void publish(int count) {
        units = count;
        phase = count == 0 ? Phase.IDLE : Phase.READY;
    }

    public int take(int requested) {
        if (requested < 0) throw new IllegalArgumentException("Negative freezer output transfer");
        if (!hasOutput()) return 0;
        int delta = Math.min(units, requested);
        publish(units - delta);
        return delta;
    }

    public void output(int value) {
        if (working() || batch == null || value < 0 || value > batch.count())
            throw new IllegalArgumentException("Invalid freezer output rollback");
        publish(value);
    }

    public int signal(int occupiedInputs) {
        int products = working() ? batch.count() : output();
        return Math.min(15, occupiedInputs + products + (amount == 0 ? 0 : 2));
    }

    public void restore(String type, int volume, Batch saved, int ticks, int products) {
        boolean validTank = volume >= 0 && volume <= CAPACITY && (volume == 0 ? type.isEmpty() : !type.isBlank());
        boolean validClock = ticks >= 0 && (ticks == 0 || saved != null && ticks <= saved.ticks() && products == 0);
        boolean validOutput = products >= 0 && (products == 0 || saved != null && products <= saved.count());
        if (!validTank || !validClock || !validOutput) throw new IllegalArgumentException("Invalid saved freezer state");
        tank(type, volume);
        batch = saved;
        if (ticks == 0) publish(products);
        else {
            phase = Phase.FREEZING;
            units = ticks;
        }
    }
}
