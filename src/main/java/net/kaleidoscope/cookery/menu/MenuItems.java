package net.kaleidoscope.cookery.menu;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;

import org.bukkit.inventory.ItemStack;

final class MenuItems {
    private MenuItems() {}

    static ItemStack build(Key id, int amount) {
        Item item = Item.byId(id);
        return item == null || item.isEmpty() ? ItemStack.empty()
                : ItemStackUtils.getBukkitStack(item.copyWithCount(amount)).clone();
    }
}
