package com.dirges.kaleidoscope.runtime.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Multi-version (1.21.1-26.3) data component queries backed by CraftEngine's Item/DataComponentKeys API
 * so main bytecode never links Paper 1.21.4+ DataComponentTypes.
 */
public final class ItemComponentAccess {
    private ItemComponentAccess() { }

    public static Item wrap(ItemStack stack) {
        return stack == null ? null : BukkitItemManager.instance().wrap(stack);
    }

    public static boolean hasComponent(ItemStack stack, Key componentKey) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = wrap(stack);
        return item != null && item.hasComponent(componentKey);
    }

    public static Object getJavaComponent(ItemStack stack, Key componentKey) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Item item = wrap(stack);
        return item == null ? null : item.getComponentAsJava(componentKey);
    }

    public static boolean hasFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = wrap(stack);
        if (item != null && item.hasComponent(DataComponentKeys.FOOD)) {
            return true;
        }
        if (!VersionHelper.isOrAbove1_21_4) {
            ItemMeta meta = stack.getItemMeta();
            return meta != null && meta.hasFood();
        }
        return false;
    }

    public static boolean hasConsumable(ItemStack stack) {
        return VersionHelper.isOrAbove1_21_2 ? hasComponent(stack, DataComponentKeys.CONSUMABLE) : hasFood(stack);
    }

    public static boolean hasUseRemainder(ItemStack stack) {
        return VersionHelper.isOrAbove1_21_2 && hasComponent(stack, DataComponentKeys.USE_REMAINDER);
    }

    public static boolean hasEquippable(ItemStack stack) {
        return VersionHelper.isOrAbove1_21_2 && hasComponent(stack, DataComponentKeys.EQUIPPABLE);
    }

    public static Key potionId(ItemStack stack) {
        Object value = getJavaComponent(stack, DataComponentKeys.POTION_CONTENTS);
        if (value instanceof String text) {
            return Key.of(text);
        }
        if (value instanceof Map<?, ?> map && map.get("potion") instanceof String text) {
            return Key.of(text);
        }
        return null;
    }

    /**
     * Returns all status effect IDs declared in the item's native consumable/food component across 1.21.1-26.3.
     */
    public static List<String> consumeEffectIds(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return List.of();
        }
        boolean modern = VersionHelper.isOrAbove1_21_2;
        Object component = getJavaComponent(stack, modern ? DataComponentKeys.CONSUMABLE : DataComponentKeys.FOOD);
        if (!(component instanceof Map<?, ?> data)
                || !(data.get(modern ? "on_consume_effects" : "effects") instanceof List<?> entries)
                || entries.isEmpty()) return List.of();

        List<String> ids = new ArrayList<>(entries.size());
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> action)) continue;
            if (!modern) {
                appendId(ids, action.get("effect"));
            } else if (action.get("effects") instanceof List<?> effects) {
                for (Object effect : effects) appendId(ids, effect);
            }
        }
        return List.copyOf(ids);
    }

    private static void appendId(List<String> ids, Object effect) {
        if (effect instanceof Map<?, ?> potion && potion.get("id") instanceof String id) ids.add(id);
    }
}
