package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.rack.RackStackTransfers;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** The 36 storage cells plus offhand; no live inventory or drop callbacks run while planning. */
public record SkewerServingPlan(List<ItemStack> items, ItemStack dropped) {
    private static final int OFF_HAND = 36;

    public static SkewerServingPlan split(List<ItemStack> before, int selected, boolean offhand, ItemStack serving) {
        return plan(before, selected, offhand, serving, true);
    }

    // The caller already owns detached stacks and uses them only for comparison and rollback.
    static SkewerServingPlan fromSnapshot(List<ItemStack> before, int selected, boolean offhand, ItemStack serving) {
        return plan(before, selected, offhand, serving, false);
    }

    private static SkewerServingPlan plan(List<ItemStack> before, int selected, boolean offhand,
                                          ItemStack serving, boolean copy) {
        if (before.size() != OFF_HAND + 1 || selected < 0 || selected >= 9)
            throw new IllegalArgumentException("Expected player storage and offhand");
        int hand = offhand ? OFF_HAND : selected;
        var original = before.get(hand);
        if (original.isEmpty() || serving == null || serving.isEmpty())
            throw new IllegalArgumentException("Empty serving");

        ItemStack[] slots = before.toArray(ItemStack[]::new);
        slots[hand] = serving.asOne();
        int left = original.getAmount() - 1;
        // The other hand has priority for merging, but an empty offhand is never auto-filled.
        if (left > 0) left = merge(slots, offhand ? selected : OFF_HAND, original, left);
        long empty = 0;
        for (int i = 0; i < OFF_HAND && left > 0; i++) {
            if (i == selected) {
                if (offhand && slots[i].isEmpty()) empty |= 1L << i;
                continue;
            }
            if (slots[i].isEmpty()) empty |= 1L << i;
            else left = merge(slots, i, original, left);
        }
        while (left > 0 && empty != 0) {
            int slot = Long.numberOfTrailingZeros(empty);
            empty &= empty - 1;
            int moved = Math.min(left, original.getMaxStackSize());
            slots[slot] = original.asQuantity(moved);
            left -= moved;
        }
        if (copy) {
            for (int i = 0; i < slots.length; i++)
                if (slots[i] == before.get(i)) slots[i] = slots[i].clone();
        }
        return new SkewerServingPlan(List.of(slots), original.asQuantity(left));
    }

    private static int merge(ItemStack[] slots, int index, ItemStack source, int remaining) {
        var stored = slots[index];
        if (stored.isEmpty()) return remaining;
        int moved = Math.min(remaining, RackStackTransfers.room(stored, source));
        if (moved != 0) slots[index] = source.asQuantity(stored.getAmount() + moved);
        return remaining - moved;
    }
}
