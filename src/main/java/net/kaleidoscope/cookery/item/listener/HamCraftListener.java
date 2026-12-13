package net.kaleidoscope.cookery.item.listener;

import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Material;
import org.bukkit.block.Crafter;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.ItemStack;

// Four servings share a single bowl. A per-ingredient remainder would return four bowls.
public final class HamCraftListener implements Listener {
    private static final Key ROAST = Key.of("kaleidoscopecookery:cold_roasted_meat");
    private static final Key HAM = Key.of("kaleidoscopecookery:cold_cut_ham_slices");

    private static int batches(ItemStack result, ItemStack[] matrix) {
        if (result == null || result.getAmount() != 1 || !HAM.equals(CraftEngineItems.getCustomItemId(result))) return 0;
        int slots = 0;
        int count = Integer.MAX_VALUE;
        for (ItemStack input : matrix) {
            if (input == null || input.isEmpty()) continue;
            if (!ROAST.equals(CraftEngineItems.getCustomItemId(input))) return 0;
            count = Math.min(count, input.getAmount());
            slots++;
        }
        return slots == 4 ? count : 0;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void craft(CraftItemEvent event) {
        ItemStack output = event.getCurrentItem();
        var inventory = event.getInventory();
        ItemStack[] matrix = inventory.getMatrix();
        int available = batches(output, matrix);
        if (available == 0 || !(event.getWhoClicked() instanceof Player player)) return;
        event.setCancelled(true);
        int count;
        if (event.isShiftClick()) {
            ItemStack all = output.asQuantity(available);
            var overflow = player.getInventory().addItem(all);
            count = available - overflow.values().stream().mapToInt(ItemStack::getAmount).sum();
            if (count == 0) return;
        } else {
            if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;
            ItemStack cursor = event.getCursor();
            if (!cursor.isEmpty() && (!cursor.isSimilar(output) || cursor.getAmount() >= cursor.getMaxStackSize())) return;
            event.getView().setCursor(output.asQuantity(cursor.getAmount() + 1));
            count = 1;
        }

        int bowls = count * 3;
        for (int i = 0; i < matrix.length; i++) {
            ItemStack input = matrix[i];
            if (input == null || input.isEmpty()) continue;
            int left = input.getAmount() - count;
            if (left > 0) matrix[i] = input.asQuantity(left);
            else if (bowls > 0) {
                matrix[i] = new ItemStack(Material.BOWL);
                bowls--;
            } else matrix[i] = null;
        }
        inventory.setMatrix(matrix);
        if (bowls > 0) {
            player.getInventory().addItem(new ItemStack(Material.BOWL, bowls)).values()
                    .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        }
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void automated(CrafterCraftEvent event) {
        if (!(event.getBlock().getState() instanceof Crafter crafter)
                || batches(event.getResult(), crafter.getInventory().getContents()) == 0) return;
        var block = event.getBlock();
        var at = block.getLocation().add(.5, .5, .5);
        if (block.getBlockData() instanceof org.bukkit.block.data.type.Crafter data) {
            String front = data.getOrientation().name().split("_", 2)[0];
            at.add(BlockFace.valueOf(front).getDirection());
        }
        block.getWorld().dropItemNaturally(at, new ItemStack(Material.BOWL, 3));
    }
}
