package com.dirges.kaleidoscope.grilling.pantry;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

class SeasoningCountsTest {
    @Test void countsDuplicateIngredientsButIgnoresUnknownAndNeutral() {
        var index = new HashMap<String, SeasoningIngredients.Ingredient>();
        for (String kind : List.of("duration","speed","strength","totem","vitality","numbness","none"))
            index.put(kind, new SeasoningIngredients.Ingredient(kind, false, List.of()));
        var values = List.of("strength","duration","numbness","totem","missing","strength","vitality","none");
        assertEquals(new SeasoningModifiers.Counts(1,0,2,1,1,1), SeasoningModifiers.summarize(values,index));
    }
}
