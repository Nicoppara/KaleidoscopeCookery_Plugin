package net.kaleidoscope.cookery.api;

import java.util.List;
import java.util.Map;

// 通过 Bukkit ServicesManager 读取当前配置的不可变快照
public interface CookeryCatalog {
    Map<String, Food> wokFoods();
    Map<String, Recipe> wokRecipes();
    Map<String, Dish> wokDishes();

    record Food(String itemId, int stirsPerItem) {}

    record Dish(String itemId, String carrierId) {}

    record Ingredient(String itemId, int amount) {}

    record Recipe(String id, Dish dish, int stirs, List<Ingredient> ingredients) {
        public Recipe {
            ingredients = List.copyOf(ingredients);
        }
    }
}
