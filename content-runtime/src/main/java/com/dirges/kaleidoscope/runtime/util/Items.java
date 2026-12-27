package com.dirges.kaleidoscope.runtime.util;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class Items {
    private Items() { }

    public static net.momirealms.craftengine.core.util.Key key(ItemStack stack) {
        return net.momirealms.craftengine.core.util.Key.of(id(stack));
    }
    public static String encodeBytes(ItemStack item){return java.util.Base64.getEncoder().encodeToString(item.serializeAsBytes());}
    public static ItemStack decodeBytes(String data,int limit){if(data.length()>limit)throw new IllegalArgumentException("Oversized stored item");return ItemStack.deserializeBytes(java.util.Base64.getDecoder().decode(data));}
    public static String id(ItemStack stack) {
        return stack == null || stack.isEmpty() ? "minecraft:air" : ItemStackUtils.wrap(stack).id().asString();
    }

    public static ItemStack create(String id, int count) {
        Item item = Item.byId(Key.of(id));
        return item == null || item.isEmpty() ? null : (ItemStack) item.count(count).platformItem();
    }

    public static void consume(Player player, ItemStack held) {
        if (player.getGameMode() != GameMode.CREATIVE) held.subtract(1);
    }

    public static void give(Player player, ItemStack item) {
        if (item != null && !item.isEmpty()) {
            player.getInventory().addItem(item).values().forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        }
    }
}
