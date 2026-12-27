package com.dirges.kaleidoscope.cookery.cooking;

import java.util.*;
import net.momirealms.craftengine.core.util.Key;

/** A source recipe consumes the declared multiset, without proportional or extra inputs. */
public record ExactFoodRecipe(Key id, Key result, ApplianceType cook, List<Key> ingredients,
                              List<Key> liquids, Key carrier, int count, int cookingTime, int stirFryCount,
                              List<Set<Key>> choices) {
    /** Retain the fixed-input constructor for modules compiled against the original API. */
    public ExactFoodRecipe(Key id, Key result, ApplianceType cook, List<Key> ingredients, List<Key> liquids,
                           Key carrier, int count, int cookingTime, int stirFryCount) {
        this(id, result, cook, ingredients, liquids, carrier, count, cookingTime, stirFryCount, List.of());
    }

    public ExactFoodRecipe {
        ingredients = List.copyOf(ingredients);
        liquids = List.copyOf(liquids);
        if (choices.isEmpty()) {
            choices = List.of();
        } else {
            if (choices.size() != ingredients.size()) throw new IllegalArgumentException("Expected one selector per slot");
            boolean flexible = false;
            var slots = new ArrayList<Set<Key>>(choices.size());
            for (int i = 0; i < choices.size(); i++) {
                var slot = Set.copyOf(choices.get(i));
                if (!slot.contains(ingredients.get(i))) throw new IllegalArgumentException("Display item outside selector");
                flexible |= slot.size() > 1;
                slots.add(slot);
            }
            choices = flexible ? List.copyOf(slots) : List.of();
        }
        if (ingredients.isEmpty() || count < 1 || cookingTime < 0 || stirFryCount < 0) throw new IllegalArgumentException("Invalid exact recipe");
    }
    static final Set<Key> TEA_BAGS = Set.of("barley", "biluochun", "butter", "oolong", "sakura_fubuki", "tieguanyin")
            .stream().map(name -> Key.of("kaleidoscopecookery:"+name+"_tea_bag")).collect(java.util.stream.Collectors.toUnmodifiableSet());

    public boolean matches(ApplianceType appliance, List<Key> input, Key liquid) {
        if (cook != appliance || input.size()!=ingredients.size() || (!liquids.isEmpty() && (liquid==null || !liquids.contains(liquid)))) return false;
        if (choices.isEmpty() && "kaleidoscopecookery:clay_pot_milk_tea".equals(result.asString()) && TEA_BAGS.containsAll(ingredients))
            return TEA_BAGS.containsAll(input);
        if (ingredients.equals(input)) return true;
        if (!choices.isEmpty()) {
            // A greedy first match can consume the only item accepted by a narrower slot.
            // Reassign earlier items along an augmenting path. Use one scratch array per query.
            int[] assignment = new int[2 * input.size()];
            for (int i = 0; i < input.size(); i++) {
                if (!assign(input, i, i + 1, assignment)) return false;
            }
            return true;
        }
        if (input.size() > Long.SIZE) return counts(ingredients).equals(counts(input));
        // Each position can be consumed once, including repeated ingredients.
        long used = 0;
        for (int i = 0; i < input.size(); i++) {
            Key wanted = input.get(i);
            int slot = 0;
            while (slot < ingredients.size()
                    && ((used & (1L << slot)) != 0 || !ingredients.get(slot).equals(wanted))) slot++;
            if (slot == ingredients.size()) return false;
            used |= 1L << slot;
        }
        return true;
    }
    private boolean assign(List<Key> input, int item, int pass, int[] assignment) {
        int n = choices.size();
        Key key = input.get(item);
        for (int slot = 0; slot < n; slot++) {
            if (assignment[n + slot] == pass || !choices.get(slot).contains(key)) continue;
            assignment[n + slot] = pass;
            int previous = assignment[slot];
            if (previous == 0 || assign(input, previous - 1, pass, assignment)) {
                assignment[slot] = item + 1;
                return true;
            }
        }
        return false;
    }

    private static Map<Key,Integer> counts(List<Key> input) {
        Map<Key,Integer> values = new LinkedHashMap<>(); input.forEach(key -> values.merge(key,1,Integer::sum)); return values;
    }
    public FlexFoodRecipe displayRecipe() {
        return FlexFoodRecipe.of(id,result,cook,counts(ingredients),liquids,carrier,false,false,cookingTime,stirFryCount,false);
    }
}
