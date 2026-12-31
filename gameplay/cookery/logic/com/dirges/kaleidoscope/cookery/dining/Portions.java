package com.dirges.kaleidoscope.cookery.dining;

import java.util.List;

record Portions(String food, int capacity, boolean stack, String second) {
    Portions {
        if (capacity < 1 || capacity > 9 || food.isBlank() || stack && !second.isEmpty())
            throw new IllegalArgumentException("Invalid portion settings");
    }

    record Change(boolean add, String next, List<String> output) {
        boolean remove() { return next == null; }
    }

    Change change(String variant, String hand) {
        int stage = variant.equals("ground") ? 0 :
                variant.length() == 7 && variant.startsWith("stage_") ? variant.charAt(6) - '0' : -1;
        int count = stack ? stage + 1 : capacity - stage;
        if (stage < 0 || stage == 0 && !variant.equals("ground") || count > capacity || count < 0) return null;
        boolean add = second.isEmpty() && food.equals(hand);
        if (add && count == capacity || stack && !add && !hand.equals("minecraft:air")) return null;
        if (count == 0 && !add) return new Change(false, null, List.of("minecraft:bowl"));
        int after = count + (add ? 1 : -1);
        int next = stack ? after - 1 : capacity - after;
        String name = next < 0 ? null : next == 0 ? "ground" : "stage_" + next;
        return new Change(add, name, add ? List.of() : second.isEmpty() ? List.of(food) : List.of(food, second));
    }
}
