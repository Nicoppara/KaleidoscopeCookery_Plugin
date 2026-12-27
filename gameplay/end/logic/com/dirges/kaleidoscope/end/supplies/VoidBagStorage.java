package com.dirges.kaleidoscope.end.supplies;

import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.cookery.lunchbag.LunchBagContents;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.item.DataComponentTypes;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.libraries.nbt.ByteTag;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import net.momirealms.craftengine.libraries.nbt.Tag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Unlimited food/potion storage, tooltip preview, and empty/filled visual state management
 * for kaleidoscope_end:void_lunch_bag.
 */
public final class VoidBagStorage {
    public static final String ID = "kaleidoscope_end:void_lunch_bag";
    public static final String EATING_ID = "kaleidoscope_end:void_lunch_bag_eating";
    public static final String DRINKING_ID = "kaleidoscope_end:void_lunch_bag_drinking";
    public static final Key ID_KEY = Key.of(ID);
    public static final Key EATING_KEY = Key.of(EATING_ID);
    public static final Key DRINKING_KEY = Key.of(DRINKING_ID);
    public static final Key POTION_KEY = Key.of("minecraft:potion");

    private static final String STORAGE_KEY = "kaleidoscope_end_void_lunch_bag";
    private static final String K_DATA_VERSION = "data_version";
    private static final String K_ITEMS = "items";
    private static final int MAX_PREVIEW_LINES = 8;

    private static final Object FOOD = DataComponentTypes.byId(DataComponentKeys.FOOD);
    private static final Object CONSUMABLE = DataComponentTypes.byId(DataComponentKeys.CONSUMABLE);
    private static final Object ITEM_MODEL = DataComponentTypes.byId(DataComponentKeys.ITEM_MODEL);
    private static final Object CUSTOM_MODEL_DATA = DataComponentTypes.byId(DataComponentKeys.CUSTOM_MODEL_DATA);
    private static final Object LORE = DataComponentTypes.byId(DataComponentKeys.LORE);

    public enum UseMode {
        NONE,
        EAT,
        DRINK
    }

    private VoidBagStorage() { }

    public static Item wrap(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return Item.empty();
        }
        Item wrapped = BukkitItemManager.instance().wrap(stack);
        return ItemUtils.isEmpty(wrapped) ? Item.empty() : wrapped;
    }

    public static boolean isBag(Item item) {
        return !ItemUtils.isEmpty(item) && ID_KEY.equals(item.id());
    }

    public static boolean isBag(ItemStack stack) {
        return stack != null && !stack.isEmpty() && ID.equals(Items.id(stack));
    }

    public static boolean isEatingForm(Item item) {
        if (ItemUtils.isEmpty(item)) {
            return false;
        }
        Key id = item.id();
        return EATING_KEY.equals(id) || DRINKING_KEY.equals(id);
    }

    public static boolean isEatingForm(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        String id = Items.id(stack);
        return EATING_ID.equals(id) || DRINKING_ID.equals(id);
    }

    public static boolean canAdd(Item food, EndPlatform platform) {
        if (ItemUtils.isEmpty(food) || isBag(food) || isEatingForm(food)
                || LunchBagContents.isLunchBag(food) || LunchBagContents.isEatingForm(food)) {
            return false;
        }
        ItemStack bukkit = ItemStackUtils.getBukkitStack(food);
        if (bukkit == null || bukkit.isEmpty() || !platform.canFitInsideContainer(bukkit)) {
            return false;
        }
        return ItemComponentAccess.hasFood(bukkit)
                || ItemComponentAccess.hasComponent(bukkit, DataComponentKeys.POTION_CONTENTS);
    }

    public static boolean canConsume(Item food) {
        if (ItemUtils.isEmpty(food)) {
            return false;
        }
        ItemStack bukkit = ItemStackUtils.getBukkitStack(food);
        return ItemComponentAccess.hasFood(bukkit) || POTION_KEY.equals(food.vanillaId());
    }

    public static UseMode useMode(List<Item> contents) {
        for (Item stored : contents) {
            if (ItemUtils.isEmpty(stored)) {
                continue;
            }
            ItemStack bukkit = ItemStackUtils.getBukkitStack(stored);
            if (ItemComponentAccess.hasFood(bukkit)) {
                return UseMode.EAT;
            }
            if (POTION_KEY.equals(stored.vanillaId())) {
                return UseMode.DRINK;
            }
        }
        return UseMode.NONE;
    }

    public static boolean isEmpty(Item bag) {
        if (ItemUtils.isEmpty(bag)) {
            return true;
        }
        Tag raw = bag.getSparrowTag(STORAGE_KEY);
        if (!(raw instanceof CompoundTag data)) {
            return true;
        }
        ListTag list = data.getList(K_ITEMS);
        return list == null || list.isEmpty();
    }

    public static List<Item> read(Item bag) {
        List<Item> items = new ArrayList<>();
        if (ItemUtils.isEmpty(bag)) {
            return items;
        }
        Tag raw = bag.getSparrowTag(STORAGE_KEY);
        if (!(raw instanceof CompoundTag data)) {
            return items;
        }
        ListTag list = data.getList(K_ITEMS);
        if (list == null || list.isEmpty()) {
            return items;
        }
        int version = data.getInt(K_DATA_VERSION, Config.itemDataFixerUpperFallbackVersion());
        for (Tag itemTag : list) {
            Object parsed = ItemStackUtils.parseMinecraftItem(itemTag, version);
            if (parsed != null) {
                Item wrapped = ItemStackUtils.wrap(parsed);
                if (!ItemUtils.isEmpty(wrapped)) {
                    items.add(wrapped);
                }
            }
        }
        return items;
    }

    public static void write(Item bag, List<Item> items) {
        List<Item> kept = new ArrayList<>(items.size());
        ListTag list = new ListTag();
        for (Item item : items) {
            if (ItemUtils.isEmpty(item)) continue;
            Tag saved = ItemStackUtils.saveMinecraftItemStackAsTag(item.minecraftItem());
            if (saved == null) continue;
            list.add(saved);
            kept.add(item);
        }
        if (list.isEmpty()) {
            bag.removeTag(STORAGE_KEY);
        } else {
            CompoundTag data = new CompoundTag();
            data.putInt(K_DATA_VERSION, VersionHelper.WORLD_VERSION);
            data.put(K_ITEMS, list);
            bag.setSparrowTag(data, STORAGE_KEY);
        }
        syncPresentation(bag, kept);
    }

    /** Inserts an entire stack with unlimited slot capacity, merging into similar stacks first. */
    public static void insert(List<Item> contents, Item stack) {
        if (ItemUtils.isEmpty(stack)) {
            return;
        }
        int remaining = stack.count();
        int maxStackSize = Math.max(1, stack.maxStackSize());
        ItemStack incomingBukkit = ItemStackUtils.getBukkitStack(stack);

        for (Item existing : contents) {
            if (remaining <= 0) {
                break;
            }
            if (ItemUtils.isEmpty(existing) || existing.count() >= maxStackSize) {
                continue;
            }
            if (ItemStackUtils.getBukkitStack(existing).isSimilar(incomingBukkit)) {
                int space = maxStackSize - existing.count();
                if (space > 0) {
                    int moved = Math.min(space, remaining);
                    existing.grow(moved);
                    remaining -= moved;
                }
            }
        }

        while (remaining > 0) {
            int count = Math.min(maxStackSize, remaining);
            contents.add(stack.copyWithCount(count));
            remaining -= count;
        }
    }

    /** Removes and returns the first non-empty stack group from contents. */
    public static Item extractGroup(List<Item> contents) {
        for (int i = 0; i < contents.size(); i++) {
            Item stack = contents.get(i);
            if (!ItemUtils.isEmpty(stack)) {
                contents.remove(i);
                return stack;
            }
        }
        return Item.empty();
    }

    public static List<Item> removeAll(Item bag) {
        List<Item> items = read(bag);
        if (!items.isEmpty()) {
            write(bag, List.of());
        }
        return items;
    }

    public static Item toEatingForm(Item bag, UseMode mode) {
        Key targetId = mode == UseMode.DRINK ? DRINKING_KEY : EATING_KEY;
        return switchForm(bag, targetId);
    }

    public static Item toBagForm(Item eating) {
        Item restored = switchForm(eating, ID_KEY);
        if (!ItemUtils.isEmpty(restored)) {
            syncPresentation(restored, read(restored));
        }
        return restored;
    }

    public static Item toBagForm(Item eating, List<Item> contents) {
        Item restored = switchForm(eating, ID_KEY);
        if (!ItemUtils.isEmpty(restored)) {
            write(restored, contents);
        }
        return restored;
    }

    private static Item switchForm(Item from, Key targetId) {
        Item template = Item.byId(targetId);
        if (ItemUtils.isEmpty(template)) {
            return Item.empty();
        }
        Item target = template.copyWithCount(1);
        Item switched = from.transmuteCopy(target.vanillaId(), from.count());
        switched.customId(targetId);
        for (Object component : new Object[] {FOOD, CONSUMABLE, ITEM_MODEL}) {
            if (component != null) {
                if (target.hasComponent(component)) {
                    switched.setExactComponent(component, target.getExactComponent(component));
                } else {
                    switched.removeComponent(component);
                }
            }
        }
        return switched;
    }

    /**
     * Migrates any legacy minecraft:bundle_contents carried over when smithing
     * kaleidoscopecookery:transmutation_lunch_bag into kaleidoscope_end:void_lunch_bag.
     */
    public static void migrateLegacyBundleContents(Item bag, EndPlatform platform) {
        if (!isBag(bag)) {
            return;
        }
        Tag raw = bag.getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS);
        if (!(raw instanceof ListTag list)) {
            return;
        }
        List<Item> contents = read(bag);
        int version = Config.itemDataFixerUpperFallbackVersion();
        for (Tag itemTag : list) {
            Object parsed = ItemStackUtils.parseMinecraftItem(itemTag, version);
            if (parsed != null) {
                Item candidate = ItemStackUtils.wrap(parsed);
                if (canAdd(candidate, platform)) {
                    insert(contents, candidate);
                }
            }
        }
        bag.removeComponent(DataComponentTypes.BUNDLE_CONTENTS);
        write(bag, contents);
    }

    public static void syncPresentation(Item bag, List<Item> contents) {
        boolean filled = !contents.isEmpty();
        syncVisualFlag(bag, filled);
        syncLore(bag, contents);
    }

    private static void syncVisualFlag(Item bag, boolean filled) {
        if (!VersionHelper.isOrAbove1_21_4 || CUSTOM_MODEL_DATA == null) {
            return;
        }
        Tag existing = bag.getComponentAsSparrowTag(CUSTOM_MODEL_DATA);
        CompoundTag cmd = existing instanceof CompoundTag compound ? compound.copy() : new CompoundTag();
        if (filled) {
            ListTag flags = new ListTag();
            flags.add(new ByteTag((byte) 1));
            cmd.put("flags", flags);
            bag.setSparrowTagComponent(CUSTOM_MODEL_DATA, cmd);
        } else {
            cmd.remove("flags");
            if (cmd.isEmpty()) {
                bag.removeComponent(CUSTOM_MODEL_DATA);
            } else {
                bag.setSparrowTagComponent(CUSTOM_MODEL_DATA, cmd);
            }
        }
    }

    private static void syncLore(Item bag, List<Item> contents) {
        if (LORE == null) {
            return;
        }
        List<Component> lore = new ArrayList<>();
        lore.add(Component.translatable("tooltip.kaleidoscope_end.void_lunch_bag.line1", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.translatable("tooltip.kaleidoscope_end.void_lunch_bag.line2", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));

        if (!contents.isEmpty()) {
            long totalCount = 0;
            for (Item item : contents) {
                totalCount += item.count();
            }
            lore.add(Component.empty());
            lore.add(Component.translatable(
                            "tooltip.kaleidoscope_end.void_lunch_bag.stored",
                            NamedTextColor.LIGHT_PURPLE,
                            Component.text(contents.size()),
                            Component.text(totalCount))
                    .decoration(TextDecoration.ITALIC, false));

            int previewCount = Math.min(contents.size(), MAX_PREVIEW_LINES);
            for (int i = 0; i < previewCount; i++) {
                Item entry = contents.get(i);
                Component name = displayNameOf(entry).colorIfAbsent(NamedTextColor.WHITE);
                lore.add(Component.text("• ", NamedTextColor.DARK_GRAY)
                        .append(name)
                        .append(Component.text(" ×" + entry.count(), NamedTextColor.GRAY))
                        .decoration(TextDecoration.ITALIC, false));
            }
            if (contents.size() > MAX_PREVIEW_LINES) {
                lore.add(Component.translatable(
                                "tooltip.kaleidoscope_end.void_lunch_bag.more",
                                NamedTextColor.DARK_GRAY,
                                Component.text(contents.size() - MAX_PREVIEW_LINES))
                        .decoration(TextDecoration.ITALIC, false));
            }
        }

        ItemStack bukkit = ItemStackUtils.getBukkitStack(bag).clone();
        ItemMeta meta = bukkit.getItemMeta();
        if (meta != null) {
            meta.lore(lore);
            bukkit.setItemMeta(meta);
            Object loreComponent = BukkitItemManager.instance().wrap(bukkit).getExactComponent(LORE);
            if (loreComponent != null) {
                bag.setExactComponent(LORE, loreComponent);
            }
        }
    }

    private static Component displayNameOf(Item item) {
        ItemStack bukkit = ItemStackUtils.getBukkitStack(item);
        ItemMeta meta = bukkit.getItemMeta();
        if (meta != null) {
            if (meta.hasDisplayName()) {
                Component display = meta.displayName();
                if (display != null) {
                    return display.decoration(TextDecoration.ITALIC, false);
                }
            }
            if (meta.hasItemName()) {
                return meta.itemName().decoration(TextDecoration.ITALIC, false);
            }
        }
        return Component.translatable(bukkit.translationKey());
    }
}
