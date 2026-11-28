package net.kaleidoscope.cookery.api;

import org.bukkit.entity.Player;

import java.util.List;

// 实现方通过 Bukkit ServicesManager 注册，菜单打开时读取一次有序的收藏菜谱 ID
// 实现方负责收藏的增删与持久化，读取回调运行在 Paper 主线程上
@FunctionalInterface
public interface WokRecipeFavorites {
    List<String> recipeIds(Player player);
}
