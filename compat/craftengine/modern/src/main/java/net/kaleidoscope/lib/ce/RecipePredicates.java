package net.kaleidoscope.lib.ce;

import java.util.Optional;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.VersionHelper;

final class RecipePredicates {
    private RecipePredicates() {}

    static Optional<Object> basePotion(String potionId) {
        if (!VersionHelper.isOrAbove26_3) return Optional.empty();
        var predicate = new JsonObject();
        predicate.addProperty("potions", potionId);
        return Optional.of(CraftEngine.instance().recipeManager().parsePotionContentsPredicate(predicate));
    }
}
