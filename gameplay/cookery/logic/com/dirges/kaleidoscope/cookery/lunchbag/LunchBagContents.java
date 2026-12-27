package com.dirges.kaleidoscope.cookery.lunchbag;

import com.dirges.kaleidoscope.cookery.ingredients.ItemKeys;
import com.dirges.kaleidoscope.cookery.ingredients.ItemMatch;
import com.dirges.kaleidoscope.cookery.world.BlockEntityNbt;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import org.bukkit.inventory.ItemStack;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import net.momirealms.craftengine.bukkit.item.DataComponentTypes;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import net.momirealms.craftengine.libraries.nbt.Tag;

import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.libraries.adventure.text.format.TextDecoration;
import java.util.ArrayList;
import java.util.List;

// bundle_contents is authoritative. The paper carrier needs its own hover preview.
public final class LunchBagContents {
    private LunchBagContents() {}

    public static final int MAX_SLOTS = 24;

    public static boolean isLunchBag(Item item) {
        return ItemMatch.is(item, ItemKeys.TRANSMUTATION_LUNCH_BAG);
    }

    public static boolean isEatingForm(Item item) {
        return ItemMatch.is(item, ItemKeys.TRANSMUTATION_LUNCH_BAG_EATING);
    }

    // 收纳态与进食态互换 内容物随组件一起搬走 进食态本身就是完整状态 崩溃时跟背包一起落盘
    public static Item toEatingForm(Item bag) {
        Item eating = switchForm(bag, ItemKeys.TRANSMUTATION_LUNCH_BAG_EATING);
        if (ItemUtils.isEmpty(eating)) return eating;
        var use = new com.google.gson.JsonObject();
        use.addProperty("consume_seconds", 1.6f);
        boolean drink = read(bag).stream().filter(LunchBagContents::canAdd).findFirst()
                .map(LunchBagContents::potion).orElse(false);
        use.addProperty("animation", drink ? "drink" : "eat");
        use.addProperty("sound", drink ? "minecraft:entity.generic.drink" : "minecraft:entity.generic.eat");
        use.addProperty("has_consume_particles", !drink);
        eating.setJsonComponent("minecraft:consumable",use);
        return eating;
    }

    public static Item toBagForm(Item eating) {
        return switchForm(eating, ItemKeys.TRANSMUTATION_LUNCH_BAG);
    }

    // 只搬内容物 名称 lore 附魔等不跟随 数量必须带上 否则整摞饭袋会被烧成一个
    private static Item switchForm(Item from, Key targetId) {
        Item target = InventoryUtils.createOrEmpty(targetId);
        if (ItemUtils.isEmpty(target)) {
            return Item.empty();
        }
        target.count(from.count());
        Tag tag = from.getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS);
        if (tag instanceof ListTag list) {
            target.setSparrowTagComponent(DataComponentTypes.BUNDLE_CONTENTS, list);
            if (targetId.equals(ItemKeys.TRANSMUTATION_LUNCH_BAG)) preview(target, read(target));
        }
        return target;
    }

    public static boolean potion(Item item) {
        return !ItemUtils.isEmpty(item) && item.id().asString().equals("minecraft:potion");
    }

    public static boolean canAdd(Item food) {
        if (ItemUtils.isEmpty(food) || isLunchBag(food) || isEatingForm(food)) return false;
        return LunchBagFood.accepts(food);
    }

    public static boolean containsForbidden(Item bag) {
        return read(bag).stream().anyMatch(item -> !canAdd(item));
    }

    // Old bags keep all components, including stored stacks, when the base item changes.
    public static Item migrate(Item bag) {
        if (!isLunchBag(bag) || bag.count()!=1 || !bag.vanillaId().asString().equals("minecraft:bundle")) return bag;
        var template=InventoryUtils.createOrEmpty(ItemKeys.TRANSMUTATION_LUNCH_BAG);
        if (ItemUtils.isEmpty(template) || !template.vanillaId().asString().equals("minecraft:paper")) return bag;
        var result=bag.transmuteCopy(template.vanillaId(),1);
        result.customId(ItemKeys.TRANSMUTATION_LUNCH_BAG);
        result.setJsonComponent("minecraft:max_stack_size",new com.google.gson.JsonPrimitive(1));
        var contents=bag.getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS);
        if (contents instanceof ListTag list) result.setSparrowTagComponent(DataComponentTypes.BUNDLE_CONTENTS,list);
        preview(result, read(result));
        return result;
    }

    public static List<Item> read(Item bag) {
        List<Item> items = new ArrayList<>(MAX_SLOTS);
        if (ItemUtils.isEmpty(bag)) {
            return items;
        }
        Tag tag = bag.getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS);
        if (!(tag instanceof ListTag list)) {
            return items;
        }
        // 传当前版本号会让 CE 的 dataVersion != currentVersion 判定恒不成立 数据修复器永远不执行
        BlockEntityNbt.loadItems(list, Config.itemDataFixerUpperFallbackVersion(), items);
        items.removeIf(ItemUtils::isEmpty);
        return items;
    }

    private static final String PREVIEW = "kaleidoscopecookery:lunch_bag_contents";

    static boolean preview(Item bag, List<Item> items) {
        var original = bag.loreComponent().orElse(List.of());
        var lines = new ArrayList<>(original);
        lines.removeIf(line -> PREVIEW.equals(line.insertion()));
        if (!items.isEmpty()) {
            lines.add(Component.text("\u888b\u5185\u98df\u7269  " + items.size() + "/" + MAX_SLOTS, NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false).insertion(PREVIEW));
            // Preserve extraction order and distinguish stacks with different names or recipes.
            int columns = items.size() > 10 ? 2 : 1;
            for (int i = 0; i < items.size(); i += columns) {
                Component row = Component.text("\u2022 ", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false).insertion(PREVIEW);
                for (int j = i; j < Math.min(items.size(), i + columns); j++) {
                    Item food = items.get(j);
                    if (j > i) row = row.append(Component.text("    \u2022 "));
                    Component name = food.hoverNameComponent().orElseGet(() ->
                            Component.translatable("item." + food.id().namespace() + "." + food.id().value()));
                    row = row.append(name).append(Component.text(" \u00d7" + food.count(), NamedTextColor.YELLOW));
                }
                lines.add(row);
            }
        }
        if (lines.equals(original)) return false;
        if (lines.isEmpty()) bag.removeComponent(DataComponentTypes.LORE);
        else bag.loreComponent(lines);
        return true;
    }

    public static void write(Item bag, List<Item> items) {
        List<Item> kept = new ArrayList<>(items.size());
        for (Item item : items) {
            if (!ItemUtils.isEmpty(item)) {
                kept.add(item);
            }
        }
        preview(bag, kept);
        // 空袋不携带原版收纳内容组件。
        if (kept.isEmpty()) {
            bag.removeComponent(DataComponentTypes.BUNDLE_CONTENTS);
            return;
        }
        bag.setSparrowTagComponent(DataComponentTypes.BUNDLE_CONTENTS,
                BlockEntityNbt.saveItems(kept));
    }

    // 只看组件 别为了判空把整个列表解析出来
    public static boolean isEmpty(Item bag) {
        if (ItemUtils.isEmpty(bag)) {
            return true;
        }
        Tag tag = bag.getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS);
        return !(tag instanceof ListTag list) || list.isEmpty();
    }

    // 返回实际放入的数量 先并已有堆叠再开新槽
    public static int add(Item bag, Item food) {
        if (!canAdd(food)) {
            return 0;
        }
        List<Item> items = read(bag);
        int added = LunchBagTransfer.insert(items,food);
        if (added > 0) {
            write(bag, items);
        }
        return added;
    }

    // 从末尾扣掉指定数量 供装填失败时回滚
    public static void remove(Item bag, int amount) {
        if (amount <= 0) {
            return;
        }
        List<Item> items = read(bag);
        int remaining = amount;
        for (int i = items.size() - 1; i >= 0 && remaining > 0; i--) {
            Item stored = items.get(i);
            int toRemove = Math.min(stored.count(), remaining);
            stored.shrink(toRemove);
            remaining -= toRemove;
        }
        write(bag, items);
    }

    public static Item removeOne(Item bag) {
        List<Item> items = read(bag);
        if (items.isEmpty()) {
            return Item.empty();
        }
        Item taken = LunchBagTransfer.takeFirst(items);
        write(bag, items);
        return taken;
    }

    // 倒出全部 返回被倒出的物品 袋空返回空列表
    public static List<Item> removeAll(Item bag) {
        List<Item> items = read(bag);
        if (!items.isEmpty()) {
            write(bag, List.of());
        }
        return items;
    }

}
