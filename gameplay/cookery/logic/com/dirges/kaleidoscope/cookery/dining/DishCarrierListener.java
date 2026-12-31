package com.dirges.kaleidoscope.cookery.dining;

import com.dirges.kaleidoscope.cookery.cooking.DishCarriers;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;

// 普通物品菜吃完退还容器 家具菜走 ReturnCarrierFunction 两条路查同一张表
// 不用 use_remainder 是因为那是烤进物品的组件 改配方老物品不跟着变 这里每次现查
public final class DishCarrierListener implements Listener {
    private final net.kaleidoscope.lib.api.inventory.DeliveryQueue returns;
    public DishCarrierListener(){returns=KaleidoscopeCookeryPlugin.instance().context().inventories().deliveryQueue(
            "pending-dish-carriers-v1.tsv",net.kaleidoscope.lib.api.inventory.InventoryService.DeliveryMode.DROP_AT_PLAYER);}


    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (DishCarriers.isEmpty()) {
            return;
        }
        Item consumed = BukkitItemManager.instance().wrap(event.getItem());
        if (ItemUtils.isEmpty(consumed)) {
            return;
        }
        Key carrier = DishCarriers.of(consumed.id());
        // Some add-on foods already return their container through vanilla.
        if (carrier == null || ItemComponentAccess.hasUseRemainder(event.getItem())) {
            return;
        }
        Item container = InventoryUtils.createOrEmpty(carrier);
        if (ItemUtils.isEmpty(container)) {
            return;
        }
        // MONITOR 阶段物品还没被扣 这时动背包会和原版的扣除撞车 延到下一 tick
        // 玩家所属 region 线程 folia 上也安全
        returns.defer(event.getPlayer(),net.momirealms.craftengine.bukkit.util.ItemStackUtils.getBukkitStack(container.copyWithCount(1)));
    }
}
