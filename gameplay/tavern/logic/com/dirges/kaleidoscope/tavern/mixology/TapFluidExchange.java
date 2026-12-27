package com.dirges.kaleidoscope.tavern.mixology;

import java.util.function.BooleanSupplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/** Leave a consumed empty item for its native tick: removal events run after every source commits. */
final class TapFluidExchange {
    private TapFluidExchange(){ }
    static boolean charge(Item item, ItemStack before, BooleanSupplier ready, BooleanSupplier commit) {
        if (before.isEmpty() || !matches(item, before)) return false;
        Location origin = item.getLocation();
        Location scratch = new Location(null, 0, 0, 0);
        if (!ready.getAsBoolean() || !unchanged(item, before, origin, scratch)) return false;

        var after = before.asQuantity(before.getAmount() - 1);
        boolean committed = false;
        try {
            item.setItemStack(after);
            if (!unchanged(item, after, origin, scratch)) return false;
            // A provider can move the entity or change its stack during either check.
            if (!ready.getAsBoolean() || !unchanged(item, after, origin, scratch)) return false;
            committed = commit.getAsBoolean();
            return committed;
        } finally {
            if (!committed && matches(item, after)) item.setItemStack(before);
        }
    }

    private static boolean unchanged(Item item, ItemStack expected, Location origin, Location scratch) {
        return matches(item, expected) && origin.equals(item.getLocation(scratch));
    }

    private static boolean matches(Item item, ItemStack expected) {
        if (!Bukkit.isOwnedByCurrentRegion(item) || !item.isValid()) return false;
        var actual = item.getItemStack();
        return actual.isEmpty() && expected.isEmpty() || actual.equals(expected);
    }
}
