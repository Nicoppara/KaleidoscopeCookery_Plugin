package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.api.CookeryCatalog;
import net.kaleidoscope.cookery.recipe.CookingRecipe;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record WokCatalog(Map<String, Food> wokFoods, Map<String, Recipe> wokRecipes,
                  Map<String, Dish> wokDishes) implements CookeryCatalog {
    public WokCatalog(WokRecipes rules) {
        this(foods(rules), recipes(rules), dishes(rules));
    }

    private static Map<String, Food> foods(WokRecipes rules) {
        Map<String, Food> result = new LinkedHashMap<>();
        rules.foods().forEach((key, stirs) -> result.put(key.asString(), new Food(key.asString(), stirs)));
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Recipe> recipes(WokRecipes rules) {
        Map<String, Recipe> result = new LinkedHashMap<>();
        for (var recipe : rules.catalog().values()) {
            var ingredients = recipe.ingredients().stream().map(group -> new Ingredient(group.accepts().getFirst().asString(),
                    group.amount(), group.accepts().stream().map(key -> key.asString()).toList())).toList();
            result.put(recipe.id(), new Recipe(recipe.id(), dish(recipe.dish()), recipe.stirs(), ingredients, recipe.maxStirs()));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Dish> dishes(WokRecipes rules) {
        Map<String, Dish> result = new LinkedHashMap<>();
        rules.catalog().forEach((id, recipe) -> result.put(id, dish(recipe.dish())));
        result.putIfAbsent("kaleidoscopecookery:burnt", dish(rules.burnt()));
        result.putIfAbsent("kaleidoscopecookery:failed", dish(rules.failed()));
        return Collections.unmodifiableMap(result);
    }

    private static Dish dish(CookingRecipe.Dish dish) {
        return new Dish(dish.item().asString(), dish.carrier().asString());
    }
}
