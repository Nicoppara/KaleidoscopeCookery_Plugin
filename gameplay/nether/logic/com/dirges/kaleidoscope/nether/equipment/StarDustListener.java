package com.dirges.kaleidoscope.nether.equipment;

import com.dirges.kaleidoscope.nether.bootstrap.KaleidoscopeNetherPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import java.util.ArrayList;
import java.util.List;
import com.dirges.kaleidoscope.runtime.recipe.DurabilityRepair;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

/** Both native secondary-click orientations: dust on the cursor or dust in the slot. */
public final class StarDustListener implements Listener {
    private final KaleidoscopeNetherPlugin plugin;
    public StarDustListener(KaleidoscopeNetherPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void use(InventoryClickEvent event) {
        if (event.getClick() != ClickType.RIGHT || event.getClickedInventory() == null || !(event.getWhoClicked() instanceof Player player)
                || !Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR
                || event.getClickedInventory() != player.getInventory()
                || (event.getSlotType() != InventoryType.SlotType.CONTAINER && event.getSlotType() != InventoryType.SlotType.QUICKBAR)
                || event.getSlot() < 0 || event.getSlot() >= 36) return;
        ItemStack cursor = event.getCursor(), slot = event.getCurrentItem();
        if (cursor == null || cursor.isEmpty() || slot == null || slot.isEmpty()) return;
        String cursorId = Items.id(cursor), slotId = Items.id(slot);
        boolean cursorDust = cursorId.equals("kaleidoscope_nether:star_dust");
        if (cursorDust == slotId.equals("kaleidoscope_nether:star_dust")) return;
        ItemStack dust = (cursorDust ? cursor : slot).clone(), target = (cursorDust ? slot : cursor).clone();
        ItemStack replacement = null, extra = null;
        String targetId = cursorDust ? slotId : cursorId;
        var upgrade = plugin.stars().find(targetId);
        if (upgrade != null) {
            ItemStack result = Items.create(upgrade.result(), upgrade.count());
            if (result == null || result.getAmount() > result.getMaxStackSize()) { event.setCancelled(true); return; }
            target.subtract(1);
            if (target.isEmpty()) replacement = result;
            else { replacement = target; extra = result; }
        } else if (!DurabilityRepair.tracksContents(targetId) && target.getAmount() == 1
                && plugin.getConfig().getBoolean("star-dust.repair-enabled", true) && target.getItemMeta() instanceof Damageable damage && damage.hasDamage()) {
            int maximum = ItemStackUtils.wrap(target).maxDamage();
            if (maximum <= 0) return;
            int percentage = plugin.getConfig().getInt("star-dust.repair-percentage", 25), flat = plugin.getConfig().getInt("star-dust.repair-flat", 150);
            try { damage.setDamage(DurabilityRepair.repairedDamage(maximum, damage.getDamage(), percentage, flat)); }
            catch (IllegalArgumentException invalid) { event.setCancelled(true); player.sendMessage("星尘修复配置无效，未消耗物品"); return; }
            if (!target.setItemMeta(damage)) { event.setCancelled(true); return; }
            replacement = target;
        }
        if (replacement == null) return;
        event.setCancelled(true);
        dust.subtract(1);
        ItemStack nextSlot = cursorDust ? replacement : dust;
        ItemStack nextCursor = cursorDust ? dust : replacement;
        if (extra == null) {
            event.setCurrentItem(nextSlot);
            event.getView().setCursor(nextCursor);
        } else {
            // A full inventory can fire item-spawn callbacks. Publish the cursor change only
            // after the inventory and any excess item have survived those callbacks.
            var before = PreparedPlayerOutput.snapshot(player.getInventory());
            int index = event.getSlot();
            if (!before.get(index).equals(slot)) return;
            var after = new ArrayList<>(before);
            after.set(index, nextSlot);
            var expectedCursor = cursor.clone();
            var view = event.getView();
            java.util.function.BooleanSupplier unchanged = () -> Bukkit.isOwnedByCurrentRegion(player)
                    && player.getOpenInventory().getTopInventory().equals(view.getTopInventory())
                    && expectedCursor.equals(view.getCursor());
            if (!PreparedPlayerOutput.exchangeInventory(player, before, after, List.of(extra), plugin, unchanged, () -> {
                if (!unchanged.getAsBoolean()) return false;
                view.setCursor(nextCursor);
                return true;
            })) return;
        }
        player.getWorld().playSound(player.getLocation(), "kaleidoscope_nether:star_dust_repair", .8f, 1);
    }
}
