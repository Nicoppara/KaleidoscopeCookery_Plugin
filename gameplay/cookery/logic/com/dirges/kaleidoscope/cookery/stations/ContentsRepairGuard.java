package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.runtime.recipe.DurabilityRepair;
import com.dirges.kaleidoscope.runtime.util.Items;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.inventory.ItemStack;

/** Repair bonuses must never create oil or mix two different oil types. */
public final class ContentsRepairGuard implements Listener {
    private static boolean gauge(ItemStack stack) {
        return stack != null && !stack.isEmpty() && DurabilityRepair.tracksContents(Items.id(stack));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void mend(PlayerItemMendEvent event) {
        if (gauge(event.getItem())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void craft(PrepareItemCraftEvent event) {
        if (!event.isRepair()) return;
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (gauge(ingredient)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void anvil(PrepareAnvilEvent event) {
        if (event.getResult() == null) return;
        var inventory = event.getInventory();
        var right = inventory.getItem(1);
        if (right == null || right.isEmpty()) return; // Allow renaming.
        var left = inventory.getItem(0);
        if (gauge(right) || (gauge(left) && right.getType() != org.bukkit.Material.ENCHANTED_BOOK))
            event.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void grindstone(PrepareGrindstoneEvent event) {
        if (event.getResult() == null) return;
        var inventory = event.getInventory();
        var first = inventory.getItem(0);
        var second = inventory.getItem(1);
        if (first == null || first.isEmpty() || second == null || second.isEmpty()) return;
        if (gauge(first) || gauge(second)) event.setResult(null);
    }
}
