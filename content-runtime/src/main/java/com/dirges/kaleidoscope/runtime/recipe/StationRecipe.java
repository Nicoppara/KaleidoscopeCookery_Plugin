package com.dirges.kaleidoscope.runtime.recipe;

import java.util.List;
import java.util.Set;

public record StationRecipe(String id, String station, List<Set<String>> ingredients,
                            String result, int count, int ticks, String carrier, String remainder) {
    public StationRecipe {
        ingredients = freezeGroups(ingredients, 16, false);
        if (ingredients.isEmpty()
                || count < 1 || count > 64 || ticks < 1 || result.isBlank()) {
            throw new IllegalArgumentException("Invalid workstation recipe: " + id);
        }
    }

    public boolean matches(List<String> input) {
        return matches(ingredients, input);
    }

    public static List<Set<String>> freezeGroups(List<Set<String>> groups, int limit, boolean allowEmpty) {
        if (groups.size() > limit) throw new IllegalArgumentException("Too many ingredient groups");
        var frozen = new java.util.ArrayList<Set<String>>(groups.size());
        for (var group : groups) {
            if (!allowEmpty && group.isEmpty()) throw new IllegalArgumentException("Empty ingredient group");
            frozen.add(Set.copyOf(group));
        }
        return List.copyOf(frozen);
    }

    public static boolean matches(List<Set<String>> groups, List<String> input) {
        int size = groups.size();
        if (size != input.size()) return false;
        if (size == 0) return true;
        if (size == 1) return groups.getFirst().contains(input.getFirst());
        if (size == 2) {
            var first = groups.get(0);
            var second = groups.get(1);
            String a = input.get(0), b = input.get(1);
            return first.contains(a) && second.contains(b) || first.contains(b) && second.contains(a);
        }
        // Positive values are one-based owners. A negative owner has been visited
        // during this augmenting path and is restored before the next group.
        int[] owners = new int[size];
        for (int i = 0; i < size; i++) {
            if (!assign(groups, input, owners, i)) return false;
            for (int j = 0; j < size; j++) owners[j] = Math.abs(owners[j]);
        }
        return true;
    }

    private static boolean assign(List<Set<String>> groups, List<String> input, int[] owners, int group) {
        var accepted = groups.get(group);
        for (int slot = 0; slot < owners.length; slot++) {
            int owner = owners[slot];
            if (owner < 0 || !accepted.contains(input.get(slot))) continue;
            owners[slot] = -owner;
            if (owner == 0 || assign(groups, input, owners, owner - 1)) {
                owners[slot] = group + 1;
                return true;
            }
        }
        return false;
    }

    public boolean accepts(String item) {
        for (var group : ingredients) if (group.contains(item)) return true;
        return false;
    }
}
