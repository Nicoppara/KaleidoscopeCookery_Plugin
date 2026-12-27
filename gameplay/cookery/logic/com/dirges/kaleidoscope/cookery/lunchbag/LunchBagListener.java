package com.dirges.kaleidoscope.cookery.lunchbag;

import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.ItemUtils;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;


public class LunchBagListener implements Listener {

    // 原版收纳袋右键会把内容物扔出去 无条件压掉
    // 不能只靠行为返回 SUCCESS_AND_CANCEL 准星指实体时 CE 的 onInteractAir 会被挡掉不派发
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (isLunchBag(event.getItem())) {
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    // 进食态被原版吃完 扣内容物并换回收纳态 不走原版扣物品
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        Item eating = wrap(event.getItem());
        if (!LunchBagContents.isEatingForm(eating)) {
            return;
        }
        event.setCancelled(true);
        LunchBagEating.finish(event.getPlayer(), event.getHand(), eating);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void restoreDeniedMeal(PlayerItemConsumeEvent event) {
        if (event.isCancelled() && LunchBagContents.isEatingForm(wrap(event.getItem()))
                && LunchBagContents.isEatingForm(wrap(event.getPlayer().getInventory().getItem(event.getHand())))) {
            var player = event.getPlayer();
            FoliaUtil.runLater(() -> LunchBagEating.restore(player), null, 1L, player);
        }
    }

    // 没吃完就松手
    @EventHandler(ignoreCancelled = true)
    public void onStopUsing(PlayerStopUsingItemEvent event) {
        if (LunchBagContents.isEatingForm(wrap(event.getItem()))) {
            LunchBagEating.restore(event.getPlayer());
        }
    }

    // 吃到一半切物品栏 滚轮是高频事件 只看原来那一格别全背包扫
    @EventHandler(ignoreCancelled = true)
    public void onHeldChange(PlayerItemHeldEvent event) {
        ItemStack previous = event.getPlayer().getInventory().getItem(event.getPreviousSlot());
        if (LunchBagContents.isEatingForm(wrap(previous))) {
            LunchBagEating.restore(event.getPlayer());
        }
    }

    // 进食态一律不许离手 取消掉落让它退回背包再换回收纳态
    // 若改成把掉落物换成收纳态 会和 restore 各自生成一个 直接刷物品
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        var dropped=wrap(event.getItemDrop().getItemStack());
        if (LunchBagContents.isLunchBag(dropped) && LunchBagContents.containsForbidden(dropped)) {
            event.setCancelled(true);
            return;
        }
        if (!LunchBagContents.isEatingForm(dropped)) {
            return;
        }
        event.setCancelled(true);
        LunchBagEating.restore(event.getPlayer());
    }

    // 硬崩溃时进食态会跟着背包落盘 重进服换回收纳态 内容物在组件里不会丢
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        LunchBagEating.restore(event.getPlayer());
        var inventory=event.getPlayer().getInventory();
        for (int slot=0;slot<inventory.getSize();slot++) {
            refreshBag(event.getPlayer(), slot);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSlotChange(io.papermc.paper.event.player.PlayerInventorySlotChangeEvent event) {
        ItemStack stack = event.getNewItemStack();
        if (!candidate(stack) || !isLunchBag(stack)) return;
        var player = event.getPlayer();
        int slot = event.getSlot();
        var plugin = com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin.instance();
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> refreshBag(player, slot), null);
    }

    private static boolean candidate(ItemStack stack) {
        return stack != null && (stack.getType() == org.bukkit.Material.BUNDLE || stack.getType() == org.bukkit.Material.PAPER);
    }

    private void refreshBag(org.bukkit.entity.Player player, int slot) {
        var inventory = player.getInventory();
        if (slot < 0 || slot >= inventory.getSize()) return;
        var stack = inventory.getItem(slot);
        if (!candidate(stack) || !isLunchBag(stack)) return;
        var original = wrap(stack.clone());
        var updated = LunchBagContents.migrate(original);
        if (updated == original && !LunchBagContents.preview(updated, LunchBagContents.read(updated))) return;
        var next = net.momirealms.craftengine.bukkit.util.ItemStackUtils.getBukkitStack(updated);
        if (!stack.equals(next) && stack.equals(inventory.getItem(slot))) inventory.setItem(slot, next);
    }

    // 旧版原版收纳袋和新版纸质底材共用装取逻辑。
    // 由饭袋处理右键交换，避免原版收纳袋的重量限制和取出顺序。
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        if (LunchBagContents.isEatingForm(wrap(current)) || LunchBagContents.isEatingForm(wrap(cursor))) {
            event.setCancelled(true);
            return;
        }
        boolean bagInSlot = isLunchBag(current);
        boolean bagOnCursor = isLunchBag(cursor);
        if (!bagInSlot && !bagOnCursor) {
            return;
        }

        // Vanilla bundles insert on primary click in either direction. Empty-side
        // clicks still need to move the whole bag without changing its contents.
        if (event.getClick() != ClickType.RIGHT) {
            if (com.dirges.kaleidoscope.cookery.lunchbag.LunchBagSlots.blocksVanillaInsert(
                    event.getClick(), current != null && !current.isEmpty(), cursor != null && !cursor.isEmpty())) {
                event.setCancelled(true);
            }
            return;
        }
        event.setCancelled(true);
        if (bagInSlot && bagOnCursor || !(event.getWhoClicked() instanceof org.bukkit.entity.Player actor)
                || !com.dirges.kaleidoscope.cookery.lunchbag.LunchBagSlots.allow(event,actor)) return;
        var inventory=event.getClickedInventory();
        var original = bagInSlot ? current : cursor;
        if (original.getAmount()!=1) return;
        var bag = LunchBagContents.migrate(wrap(original.clone()));
        var other = bagInSlot ? cursor : current;
        boolean extracting = other == null || other.isEmpty();
        ItemStack next;
        if (extracting) {
            var taken = LunchBagContents.removeOne(bag);
            if (ItemUtils.isEmpty(taken)) return;
            next = net.momirealms.craftengine.bukkit.util.ItemStackUtils.getBukkitStack(taken);
            if (!bagInSlot && next.getAmount()>inventory.getMaxStackSize()) return;
        } else {
            int moved = LunchBagContents.add(bag,wrap(other.clone()));
            if (moved <= 0) return;
            next = moved==other.getAmount() ? null : other.asQuantity(other.getAmount()-moved);
        }
        var updated = net.momirealms.craftengine.bukkit.util.ItemStackUtils.getBukkitStack(bag);
        event.setCurrentItem(bagInSlot ? updated : next);
        event.getView().setCursor(bagInSlot ? next : updated);
        actor.playSound(actor.getLocation(), extracting ? org.bukkit.Sound.ITEM_BUNDLE_REMOVE_ONE
                : org.bukkit.Sound.ITEM_BUNDLE_INSERT, .8f, .8f + java.util.concurrent.ThreadLocalRandom.current().nextFloat()*.4f);
    }

    // 右键拖拽也能往收纳袋里塞
    @EventHandler(ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isLunchBag(event.getOldCursor()) || isLunchBag(event.getCursor())) {
            event.setCancelled(true);
            return;
        }
        for (int raw : event.getRawSlots()) {
            if (isLunchBag(event.getView().getItem(raw)) || isLunchBag(event.getNewItems().get(raw))) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // 潜行左键倒出全部
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onSneakLeftClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        if (action == Action.LEFT_CLICK_BLOCK && event.useInteractedBlock()==Event.Result.DENY) return;
        if (!event.getPlayer().isSneaking() || !isLunchBag(event.getItem())) {
            return;
        }
        org.bukkit.entity.Player bukkitPlayer = event.getPlayer();
        InteractionHand hand = event.getHand() == EquipmentSlot.OFF_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (event.getHand()==null) return;
        var actual = bukkitPlayer.getInventory().getItem(event.getHand());
        if (actual == null || actual.getAmount()!=1 || !actual.equals(event.getItem())) return;
        event.setCancelled(true);
        if (LunchBagContents.containsForbidden(wrap(actual))) return;
        LunchBagEating.dropContents(BukkitAdaptor.adapt(bukkitPlayer), hand, wrap(actual));
    }

    private boolean isLunchBag(ItemStack stack) {
        return LunchBagContents.isLunchBag(wrap(stack));
    }

    private Item wrap(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return Item.empty();
        }
        Item item = BukkitItemManager.instance().wrap(stack);
        return ItemUtils.isEmpty(item) ? Item.empty() : item;
    }
}
