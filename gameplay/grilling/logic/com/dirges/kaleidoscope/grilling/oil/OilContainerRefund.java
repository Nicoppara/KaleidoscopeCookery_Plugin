package com.dirges.kaleidoscope.grilling.oil;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** Shared source main-hand replacement for a single liquid-oil bucket. */
public record OilContainerRefund(ItemStack hand, List<ItemStack> overflow) {
    public static OilContainerRefund prepare(ItemStack sourceBucket, GameMode mode) {
        if (sourceBucket.isEmpty()) throw new IllegalArgumentException("Missing oil bucket");
        if (mode == GameMode.CREATIVE) return new OilContainerRefund(sourceBucket, List.of());
        var empty = new ItemStack(Material.BUCKET);
        if (sourceBucket.getAmount() == 1) return new OilContainerRefund(empty, List.of());
        // Commands or other plugins can create nonstandard stacks. Preserve their remaining input.
        return new OilContainerRefund(sourceBucket.asQuantity(sourceBucket.getAmount()-1), List.of(empty));
    }
}
