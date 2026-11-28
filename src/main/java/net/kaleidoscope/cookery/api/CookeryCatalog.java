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

    // itemId 是默认图标，acceptedItemIds 中的物品共用同一份数
    record Ingredient(String itemId, int amount, List<String> acceptedItemIds) {
        public Ingredient {
            acceptedItemIds = List.copyOf(acceptedItemIds);
        }

        public Ingredient(String itemId, int amount) {
            this(itemId, amount, List.of(itemId));
        }
    }

    // stirs 和 maxStirs 分别是替换食材组合的最低和最高翻炒次数
    record Recipe(String id, Dish dish, int stirs, List<Ingredient> ingredients, int maxStirs) {
        public Recipe {
            ingredients = List.copyOf(ingredients);
        }

        public Recipe(String id, Dish dish, int stirs, List<Ingredient> ingredients) {
            this(id, dish, stirs, ingredients, stirs);
        }
    }
}
