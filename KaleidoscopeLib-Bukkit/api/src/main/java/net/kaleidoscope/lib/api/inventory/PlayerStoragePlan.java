package net.kaleidoscope.lib.api.inventory;

import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Native add order: selected/offhand/other merges, then empty main storage; no empty offhand or armor. */
public record PlayerStoragePlan(List<ItemStack> inventory,ItemStack excess) {
    public PlayerStoragePlan {inventory=inventory.stream().map(InventoryTransactions::copy).toList();excess=InventoryTransactions.copy(excess);}
    @Override public List<ItemStack> inventory(){return inventory.stream().map(InventoryTransactions::copy).toList();}
    @Override public ItemStack excess(){return InventoryTransactions.copy(excess);}
    public static PlayerStoragePlan add(List<ItemStack> before,int selected,ItemStack incoming){
        if(before.size()!=37||selected<0||selected>8||incoming==null||InventoryTransactions.empty(incoming))throw new IllegalArgumentException("Expected player storage, offhand and incoming item");
        var next = new ArrayList<>(before);
        var excess = addToStorage(next, selected, incoming);
        return new PlayerStoragePlan(next, excess);
    }

    // The caller owns the list. Replace slots without mutating any of the input stacks.
    static ItemStack addToStorage(List<ItemStack> slots, int selected, ItemStack incoming) {
        int remaining = incoming.getAmount();
        int maximum = incoming.getMaxStackSize();
        remaining = merge(slots, selected, incoming, maximum, remaining);
        if (remaining > 0) remaining = merge(slots, 36, incoming, maximum, remaining);
        for (int slot = 0; slot < 36 && remaining > 0; slot++) {
            if (slot != selected) remaining = merge(slots, slot, incoming, maximum, remaining);
        }
        for (int slot = 0; slot < 36 && remaining > 0; slot++) {
            if (!InventoryTransactions.empty(slots.get(slot))) continue;
            int moved = Math.min(maximum, remaining);
            slots.set(slot, incoming.asQuantity(moved));
            remaining -= moved;
        }
        return incoming.asQuantity(remaining);
    }

    private static int merge(List<ItemStack> slots, int slot, ItemStack incoming, int maximum, int remaining) {
        var stored = slots.get(slot);
        if (InventoryTransactions.empty(stored) || stored.getAmount() >= maximum || !stored.isSimilar(incoming)) {
            return remaining;
        }
        int moved = Math.min(maximum - stored.getAmount(), remaining);
        slots.set(slot, incoming.asQuantity(stored.getAmount() + moved));
        return remaining - moved;
    }
}
