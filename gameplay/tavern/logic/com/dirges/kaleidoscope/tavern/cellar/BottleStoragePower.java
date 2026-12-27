package com.dirges.kaleidoscope.tavern.cellar;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

/** Wooden cellar cabinets share the same appearance on both sides of a redstone pulse. */
public final class BottleStoragePower {
    private Boolean remembered;

    public static ImmutableBlockState place(ImmutableBlockState state, BooleanSupplier signal) {
        var property = state.<Boolean>getProperty("powered");
        return property == null ? state : state.with(property, signal.getAsBoolean());
    }

    // Initial placement and pre-existing saves without a power bit start at the current
    // signal. Loading a powered cabinet must never dispense a bottle by itself.
    boolean current(ImmutableBlockState state, BooleanSupplier signal) {
        var property = state.<Boolean>getProperty("powered");
        if (property != null) return state.get(property);
        if (remembered == null) remembered = signal.getAsBoolean();
        return remembered;
    }

    boolean set(ImmutableBlockState state, boolean next, Predicate<ImmutableBlockState> write) {
        var property = state.<Boolean>getProperty("powered");
        if (property != null) return write.test(state.with(property, next));
        remembered = next;
        return true;
    }

    void save(CompoundTag data) {
        if (remembered != null) data.putBoolean("powered", remembered);
    }

    void load(CompoundTag data) {
        remembered = data.containsKey("powered") ? data.getBoolean("powered", false) : null;
    }
}
