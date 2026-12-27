package com.dirges.kaleidoscope.cookery.ingredients;

import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Material;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.ItemStack;

/** Four single-serving dishes become one platter. Leave three bowls in the grid. */
public final class HamSlicesCraft implements Listener {
    private static final Key RESULT = Key.of("kaleidoscopecookery:cold_cut_ham_slices");
    private static final Key MEAT = Key.of("kaleidoscopecookery:cold_roasted_meat");

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void craft(CraftItemEvent event) {
        var grid = event.getInventory();
        var result = grid.getResult();
        if (result == null || result.isEmpty() || !RESULT.equals(CraftEngineItems.getCustomItemId(result))) return;
        var matrix = grid.getMatrix();
        int used = 0;
        for (int i = 0; i < matrix.length; i++) {
            var item = matrix[i];
            if (item == null || item.isEmpty()) continue;
            if (!MEAT.equals(CraftEngineItems.getCustomItemId(item))) return;
            if (item.getAmount() != 1) { event.setCancelled(true); return; }
            matrix[i] = ++used <= 3 ? new ItemStack(Material.BOWL) : null;
        }
        if (used != 4) return;
        event.setCancelled(true);
        boolean shift = event.isShiftClick();
        if (!shift && (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT
                || !event.getCursor().isEmpty())) return;
        var inventory = event.getWhoClicked().getInventory();
        int slot = shift ? inventory.firstEmpty() : -1;
        if (shift && slot < 0) return;
        var output = result.clone();
        grid.setResult(null);
        grid.setMatrix(matrix);
        if (shift) inventory.setItem(slot, output);
        else event.getView().setCursor(output);
    }
}
