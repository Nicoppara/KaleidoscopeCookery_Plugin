package com.dirges.kaleidoscope.grilling.skewers;

import java.util.List;
import java.util.Set;

/** Threading is ordered; workbench recipes deliberately use a different matcher. */
public record SkewerRecipeDefinition(String raw, String cooked, String threadingResult, List<Set<String>> ingredients) {
    public SkewerRecipeDefinition {
        // An empty resolved tag cannot match, but still owns its raw/cooked result mapping.
        if (raw.isBlank() || ingredients.isEmpty() || ingredients.size() > 3) {
            throw new IllegalArgumentException("Invalid threading recipe: " + raw);
        }
        var slots = new java.util.ArrayList<Set<String>>(ingredients.size());
        for (var choices : ingredients) slots.add(Set.copyOf(choices));
        ingredients = List.copyOf(slots);
    }

    public boolean prefix(List<String> input) {
        if (input.size() > ingredients.size()) return false;
        for (int slot = 0; slot < input.size(); slot++) if (!ingredients.get(slot).contains(input.get(slot))) return false;
        return true;
    }

    public boolean matches(List<String> input) { return input.size() == ingredients.size() && prefix(input); }
    public String result() { return threadingResult.isEmpty() ? raw : threadingResult; }
}
