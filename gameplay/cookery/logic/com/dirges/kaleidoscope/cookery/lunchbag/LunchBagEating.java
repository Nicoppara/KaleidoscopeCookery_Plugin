package com.dirges.kaleidoscope.cookery.lunchbag;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.runtime.item.NativeConsumptionBridge;
import com.dirges.kaleidoscope.cookery.kitchen.KaleidoscopeAdvancements;
import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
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
    static boolean begin(Player player, InteractionHand hand, Item bag, boolean drink) {
        Item eating = LunchBagContents.toEatingForm(bag, drink);
        if (ItemUtils.isEmpty(eating)) {
            return false;
        }
        player.setItemInHand(hand, eating);

        org.bukkit.entity.Player bukkitPlayer = (org.bukkit.entity.Player) player.platformPlayer();
        FoliaUtil.runLater(
                () -> cancelIfNotEating(bukkitPlayer), null, START_GRACE_TICKS, bukkitPlayer);
        return true;
    }

    public static void finish(org.bukkit.entity.Player actor, EquipmentSlot hand, Item eating) {
        var inventory = actor.getInventory();
        var original = inventory.getItem(hand).clone();
        if (!original.equals(ItemStackUtils.getBukkitStack(eating)) || original.getAmount() != 1) return;
        var bag = LunchBagContents.toBagForm(eating);
        if (ItemUtils.isEmpty(bag)) return;
        var contents = LunchBagContents.read(bag);
        var player = net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(actor);
        inventory.setItem(hand, ItemStackUtils.getBukkitStack(bag));
        new LunchBagConsumptionEngine<Item>() {
            private ItemStack expected = inventory.getItem(hand).clone();
            private boolean consumed;

            @Override protected boolean full() { return actor.getFoodLevel() >= MAX_FOOD_LEVEL; }
            @Override protected boolean remaining(Item stack) { return stack.count() > 0; }
            @Override protected Serving select(Item stack, boolean full) {
                if (!LunchBagContents.canAdd(stack)) return Serving.SKIP;
                if (LunchBagContents.potion(stack)) return Serving.POTION;
                return full ? Serving.SKIP : Serving.FOOD;
            }
            @Override protected boolean consumeOne(Item stack) {
                if (!actor.isOnline() || actor.isDead() || !org.bukkit.Bukkit.isOwnedByCurrentRegion(actor)
                        || !expected.equals(inventory.getItem(hand))) return false;
                var foodId = stack.id();
                Item single = stack.copyWithCount(1);
                ItemStack meal = ItemStackUtils.getBukkitStack(single);
                if (!NativeConsumptionBridge.canConsume(actor, meal) || !expected.equals(inventory.getItem(hand))) return false;
                // Publish the debit before invoking native callbacks, which may change the hand.
                stack.shrink(1);
                LunchBagContents.write(bag, contents);
                inventory.setItem(hand, ItemStackUtils.getBukkitStack(bag));
                expected = inventory.getItem(hand).clone();
                ItemStack remainder = NativeGameplay.bridge().finishUsingItem(actor, meal);
                if (!consumed) KaleidoscopeAdvancements.recordEvent(actor, "use_transmutation_lunch_bag");
                consumed = true;
                if (actor.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                    if (!remainder.isEmpty()) InventoryUtils.give(player, BukkitItemManager.instance().wrap(remainder));
                    else {
                        var carrier = com.dirges.kaleidoscope.cookery.cooking.DishCarriers.of(foodId);
                        if (carrier != null) InventoryUtils.give(player, InventoryUtils.createOrEmpty(carrier));
                    }
                }
                com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin.instance()
                        .applyFoodEffects(actor, foodId.asString());
                return org.bukkit.Bukkit.isOwnedByCurrentRegion(actor) && actor.isOnline() && !actor.isDead();
            }
        }.consume(contents, LunchBagConsumptionEngine.Bag.COOKERY);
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

    // 判据只能是手有没有抬起 宽限期 20t 短于进食 32t 这个兜底必然在进食中途触发一次
    // 再加附加条件一旦判失败就当场 restore 打断进食 残留交给 onStopUsing/onHeldChange/onDrop/onJoin 兜底
    private static void cancelIfNotEating(org.bukkit.entity.Player bukkitPlayer) {
        if (bukkitPlayer.isOnline() && !bukkitPlayer.isHandRaised()) {
            restore(bukkitPlayer);
        }
    }

    // 倒出全部 供潜行左键用
    public static void dropContents(Player player, InteractionHand hand, Item bag) {
        var actual = player.getItemInHand(hand);
        if (ItemUtils.isEmpty(actual) || actual.count()!=1 || !LunchBagContents.isLunchBag(actual)
                || !actual.isSimilar(bag)) return;
        bag = actual.copyWithCount(1);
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
