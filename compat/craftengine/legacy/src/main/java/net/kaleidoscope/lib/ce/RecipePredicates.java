package net.kaleidoscope.lib.ce;

import java.util.Optional;

final class RecipePredicates {
    private RecipePredicates() {}

    static Optional<Object> basePotion(String potionId) {
        // CE through 26.9 uses the module's DataComponentPredicate.
        return Optional.empty();
    }
}
