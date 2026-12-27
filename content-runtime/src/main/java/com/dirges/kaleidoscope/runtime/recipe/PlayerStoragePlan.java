package com.dirges.kaleidoscope.runtime.recipe;
import org.bukkit.inventory.ItemStack;
import java.util.List;
/** Compatibility facade for the shared player storage planner. */
public record PlayerStoragePlan(List<ItemStack> inventory,ItemStack excess) {
    public static PlayerStoragePlan add(List<ItemStack> before,int selected,ItemStack incoming){var result=net.kaleidoscope.lib.api.inventory.PlayerStoragePlan.add(before,selected,incoming);return new PlayerStoragePlan(result.inventory(),result.excess());}
}
