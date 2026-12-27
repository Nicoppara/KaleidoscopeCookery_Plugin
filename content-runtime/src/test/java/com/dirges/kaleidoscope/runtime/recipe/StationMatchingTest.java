package com.dirges.kaleidoscope.runtime.recipe;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

class StationMatchingTest {
    @Test void matchesExhaustiveSmallRecipesWithOverlappingGroups() {
        var choices = List.of(Set.of("a"), Set.of("b"), Set.of("a","b"), Set.<String>of());
        for (int n = 0; n <= 4; n++) {
            for (int mask = 0; mask < (1 << (2*n)); mask++) {
                var groups = new ArrayList<Set<String>>();
                for (int i = 0; i < n; i++) groups.add(choices.get((mask >> (2*i)) & 3));
                for (int bits = 0; bits < (1 << n); bits++) {
                    var input = new ArrayList<String>();
                    for (int i = 0; i < n; i++) input.add((bits & (1<<i)) == 0 ? "a" : "b");
                    assertEquals(possible(groups,input,0,0), StationRecipe.matches(groups,input));
                }
            }
        }
    }

    private boolean possible(List<Set<String>> groups, List<String> input, int index, int used) {
        if (index == groups.size()) return true;
        for (int i = 0; i < input.size(); i++)
            if ((used & (1<<i)) == 0 && groups.get(index).contains(input.get(i))
                    && possible(groups, input, index+1, used | (1<<i))) return true;
        return false;
    }
}
