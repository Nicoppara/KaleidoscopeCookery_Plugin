package net.kaleidoscope.cookery.item;

import net.kaleidoscope.cookery.api.KaleidoscopeAdvancements;

import net.kaleidoscope.cookery.util.FoliaUtil;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.ItemUtils;
import org.bukkit.Sound;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.List;

// 饭袋进食态的生命周期
// 原版收纳袋没有进食动画 所以右键时把手里的物品临时换成可食用的进食态 由原版驱动动画与中断 吃完再换回收纳态
public final class LunchBagEating {
    private LunchBagEating() {}

    private static final int MAX_FOOD_LEVEL = 20;
    private static final float DROP_VOLUME = 1.0f;
    private static final float DROP_PITCH = 1.0f;
    // 换成进食态后客户端要隔一两 tick 才会重新发起使用 超过这个宽限还没抬手就说明只是点了一下 换回收纳态
    private static final int START_GRACE_TICKS = 20;
    // 换成进食态 玩家按住右键时客户端会自行重新发起使用 原版据 consumable 组件播放进食动画
    public static void begin(Player player, InteractionHand hand, Item bag) {
        if (((org.bukkit.entity.Player) player.platformPlayer()).getFoodLevel() >= MAX_FOOD_LEVEL
                && LunchBagContents.read(bag).stream().noneMatch(LunchBagContents::isPotion)) return;
        Item eating = LunchBagContents.toEatingForm(bag);
        if (ItemUtils.isEmpty(eating)) {
            return;
        }
        player.setItemInHand(hand, eating);

        org.bukkit.entity.Player bukkitPlayer = (org.bukkit.entity.Player) player.platformPlayer();
        FoliaUtil.runLater(
                () -> cancelIfNotEating(bukkitPlayer), null, START_GRACE_TICKS, bukkitPlayer);
    }

    // 吃完一口 扣掉第一格的一个并结算营养 直接把收纳态写回手上
    // 不走 restore 扫背包 免得和原版正在进行的物品栏改动抢同一个物品
    public static void finish(org.bukkit.entity.Player bukkitPlayer, EquipmentSlot hand, Item eating) {
        List<Item> items = LunchBagContents.read(eating);
        boolean full = bukkitPlayer.getFoodLevel() >= MAX_FOOD_LEVEL;
        boolean consumed = false;
        outer: for (Item stored : items) {
            if (!LunchBagContents.canAdd(stored) || (full && !LunchBagContents.isPotion(stored))) continue;
            while (stored.count() > 0) {
                ItemStack one = ItemStackUtils.getBukkitStack(stored.copyWithCount(1));
                var event = new org.bukkit.event.player.PlayerItemConsumeEvent(bukkitPlayer, one, hand);
                if (!event.callEvent()) break outer;
                Item actual = BukkitItemManager.instance().wrap(event.getItem());
                if (!LunchBagContents.canAdd(actual)) break outer;
                Object remainder = net.kaleidoscope.cookery.nms.NmsBridgeProvider.bridge()
                        .finishFood(actual.copyWithCount(1).minecraftItem(), bukkitPlayer);
                ItemStack returned = event.getReplacement() != null ? event.getReplacement()
                        : ItemStackUtils.getBukkitStack(remainder);
                if (bukkitPlayer.getGameMode() != org.bukkit.GameMode.CREATIVE && returned != null && !returned.getType().isAir()) {
                    InventoryUtils.give(net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(bukkitPlayer),
                            BukkitItemManager.instance().wrap(returned));
                }
                stored.shrink(1);
                consumed = true;
                if (full || bukkitPlayer.getFoodLevel() >= MAX_FOOD_LEVEL) break outer;
            }
        }
        if (consumed) {
            LunchBagContents.write(eating, items);
            KaleidoscopeAdvancements.recordEvent(bukkitPlayer, "use_transmutation_lunch_bag");
        }
        Item bag = LunchBagContents.toBagForm(eating);
        if (ItemUtils.isEmpty(bag)) {
            return;
        }
        bukkitPlayer.getInventory().setItem(hand, ItemStackUtils.getBukkitStack(bag));
        bukkitPlayer.updateInventory();
    }

    // 把玩家身上所有进食态换回收纳态 松手 切槽 重进服都走这里
    public static void restore(org.bukkit.entity.Player bukkitPlayer) {
        PlayerInventory inventory = bukkitPlayer.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            Item wrapped = BukkitItemManager.instance().wrap(stack);
            if (!LunchBagContents.isEatingForm(wrapped)) {
                continue;
            }
            Item bag = LunchBagContents.toBagForm(wrapped);
            if (ItemUtils.isEmpty(bag)) {
                continue;
            }
            inventory.setItem(slot, ItemStackUtils.getBukkitStack(bag));
            changed = true;
        }

        if (changed) {
            bukkitPlayer.updateInventory();
        }
    }

    // 判据只能是手有没有抬起 宽限期 20t 短于进食 40t 这个兜底必然在进食中途触发一次
    // 再加附加条件一旦判失败就当场 restore 打断进食 残留交给 onStopUsing/onHeldChange/onDrop/onJoin 兜底
    private static void cancelIfNotEating(org.bukkit.entity.Player bukkitPlayer) {
        if (bukkitPlayer.isOnline() && !bukkitPlayer.isHandRaised()) {
            restore(bukkitPlayer);
        }
    }

    // 倒出全部 供潜行左键用
    public static void dropContents(Player player, InteractionHand hand, Item bag) {
        List<Item> contents = LunchBagContents.removeAll(bag);
        if (contents.isEmpty()) {
            return;
        }
        // 内容物已经发给玩家了 袋子必须写回 否则倒一次刷一次
        player.setItemInHand(hand, bag);
        contents.forEach(item -> InventoryUtils.give(player, item));
        org.bukkit.entity.Player bukkitPlayer = (org.bukkit.entity.Player) player.platformPlayer();
        bukkitPlayer.playSound(bukkitPlayer.getLocation(), Sound.ITEM_BUNDLE_DROP_CONTENTS, DROP_VOLUME, DROP_PITCH);
    }
}
