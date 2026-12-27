package net.kaleidoscope.lib.api.recipe;

import java.util.*;
import java.util.function.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Shared presentation; modules provide recipes and editor actions, without importing CE GUI classes. */
public interface RecipeMenuService {
    record Preview(List<List<ItemStack>> ingredients, List<ItemStack> containers, ItemStack result, ItemStack process) {
        public Preview {
            ingredients = ingredients.stream().map(List::copyOf).toList();
            containers = List.copyOf(containers);
        }
    }
    record Entry(String id, Function<Player, ItemStack> icon, Consumer<Player> browse, Consumer<Player> edit,
                 Function<Player, Preview> preview) {
        public Entry { Objects.requireNonNull(id); Objects.requireNonNull(icon); Objects.requireNonNull(browse); }
        public Entry(String id, Function<Player, ItemStack> icon, Consumer<Player> browse, Consumer<Player> edit) {
            this(id, icon, browse, edit, null);
        }
    }
    record Category(String id, String title, String browsePermission, String editPermission,
                    Function<Player, List<Entry>> entries) {
        public Category {
            if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) throw new IllegalArgumentException("Expected namespace:category");
            Objects.requireNonNull(title); Objects.requireNonNull(browsePermission); Objects.requireNonNull(editPermission); Objects.requireNonNull(entries);
        }
    }
    AutoCloseable register(Category category);
    default boolean canBrowse(Player player, String categoryId) { return false; }
    /** Must run on this player's entity thread. Permissions are checked at open and every click. */
    void open(Player player, String categoryId, boolean editing);
    default void open(Player player, String categoryId, boolean editing, Consumer<Player> back) {
        open(player, categoryId, editing);
    }
}
