package com.dirges.kaleidoscope.worldliquor.freezer;

import java.util.*;
import com.dirges.kaleidoscope.runtime.recipe.RecipesByFluid;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.recipe.IngredientSelectors;
import com.dirges.kaleidoscope.runtime.recipe.ItemRecipeCatalog;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public final class FreezerRecipes extends ItemRecipeCatalog<FreezerRecipe, FreezerRecipes.Index> {
    record Index(List<FreezerRecipe> all, RecipesByFluid<FreezerRecipe> byInput) {
        Index(List<FreezerRecipe> recipes) {
            this(List.copyOf(recipes), new RecipesByFluid<>(recipes, FreezerRecipe::fluid, recipe -> recipe.ingredients().size()));
        }
    }

    public FreezerRecipes(AddonPlugin plugin) {
        super(plugin, "kaleidoscope_tavern:freezer_recipes", "tavern world liquor freezer recipes", new Index(List.of()));
    }

    @Override
    protected FreezerRecipe read(Key id, ConfigSection data) {
        var groups = data.getStringList("ingredients").stream().map(IngredientSelectors::parse).toList();
        var carriers = Set.copyOf(data.getStringList("carriers"));
        return new FreezerRecipe(id.asString(), data.getNonNullIdentifier("fluid").asString(), data.getInt("amount", 1000),
                groups, data.getNonNullIdentifier("result").asString(), data.getInt("count", 1), data.getInt("ticks", 1200),
                data.getNonNullIdentifier("texture").asString(), carriers);
    }

    @Override
    protected Index compile(Map<Key, FreezerRecipe> source, IngredientSelectors selectors) {
        List<FreezerRecipe> active = new ArrayList<>();
        for (var recipe : source.values()) {
            var groups = selectors.resolve(recipe.ingredients());
            var carriers = selectors.resolve(recipe.carriers());
            if (groups.stream().anyMatch(Set::isEmpty) || (!recipe.carriers().isEmpty() && carriers.isEmpty())) continue;
            active.add(new FreezerRecipe(recipe.id(), recipe.fluid(), recipe.amount(), groups, recipe.result(),
                    recipe.count(), recipe.ticks(), recipe.texture(), carriers));
        }
        return new Index(active);
    }

    public long version() { return revision(); }
    public List<FreezerRecipe> all() { return index().all(); }

    public FreezerRecipe match(String fluid, int amount, List<String> inputs) {
        for (var recipe : index().byInput().candidates(fluid, inputs.size())) {
            if (recipe.matches(fluid, amount, inputs)) return recipe;
        }
        return null;
    }
}
