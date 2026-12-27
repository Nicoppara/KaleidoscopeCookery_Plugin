package com.dirges.kaleidoscope.grilling.skewers;

import java.util.*;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/** The source reserves inventory slots in order; it does not backtrack overlapping selectors. */
public final class SkewerBookRules {
    private SkewerBookRules() { }
    public record Reservation(Map<Integer, Integer> amounts, int missing) {
        public Reservation { amounts = Map.copyOf(amounts); }
        public boolean complete() { return missing < 0; }
    }
    public static Reservation reserve(List<Set<String>> ingredients, List<String> inventory, List<Integer> counts, int selected) {
        if (inventory.size() != counts.size()) throw new IllegalArgumentException("Mismatched slot counts");
        return reserve(ingredients, inventory.size(), selected, inventory::get, counts::get);
    }

    static Reservation reserve(List<Set<String>> ingredients, int size, int selected,
                               IntFunction<String> itemId, IntUnaryOperator count) {
        if (ingredients.isEmpty() || ingredients.size() > 3 || size < 0 || size > 41)
            throw new IllegalArgumentException("Invalid skewer recipe inventory");
        String[] ids = new String[size];
        Map<Integer, Integer> reserved = new LinkedHashMap<>();
        for (int ingredient = 0; ingredient < ingredients.size(); ingredient++) {
            boolean found = false;
            for (int slot = 0; slot < size; slot++) {
                if (slot == selected || slot == 40) continue;
                int taken = reserved.getOrDefault(slot, 0);
                if (count.applyAsInt(slot) <= taken) continue;
                if (ids[slot] == null) ids[slot] = itemId.apply(slot);
                if (ingredients.get(ingredient).contains(ids[slot])) {
                    reserved.put(slot, taken + 1); found = true; break;
                }
            }
            if (!found) return new Reservation(Map.of(), ingredient);
        }
        return new Reservation(reserved, -1);
    }
}
