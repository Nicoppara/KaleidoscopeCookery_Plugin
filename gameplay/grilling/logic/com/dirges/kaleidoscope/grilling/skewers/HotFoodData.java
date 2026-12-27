package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.pantry.PotSeasonings;
import com.dirges.kaleidoscope.runtime.effect.HotFoodRules;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Heat metadata is independent of food/seasoning data and ordinary custom item components. */
public final class HotFoodData {
    private static final NamespacedKey HEAT = new NamespacedKey("kaleidoscope_grilling", "hot_until");
    public record Merge(ItemStack target, ItemStack carried, int moved) { }
    private HotFoodData() { }
    public static Long expiry(ItemStack item) {
        return item == null || item.isEmpty() || !item.getPersistentDataContainer().has(HEAT, PersistentDataType.LONG) ? null : item.getPersistentDataContainer().get(HEAT, PersistentDataType.LONG);
    }
    public static boolean hot(ItemStack item, World world) {
        return hot(expiry(item), world.getGameTime());
    }
    private static boolean hot(Long until, long ticks) { return until != null && until > ticks && until < 100_000_000_000L; }
    public static long remaining(ItemStack item, World world) {
        return remaining(expiry(item), world.getGameTime());
    }
    private static long remaining(Long until, long ticks) { return !hot(until, ticks) ? 0 : until - ticks; }
    public static void heat(ItemStack item, long until) { item.editMeta(meta -> meta.getPersistentDataContainer().set(HEAT, PersistentDataType.LONG, PotSeasonings.bucketHeat(until))); }
    public static boolean clearExpired(ItemStack item, World world) {
        if (item == null || item.isEmpty() || !item.getPersistentDataContainer().has(HEAT) || hot(item, world)) return false;
        item.editMeta(meta -> meta.getPersistentDataContainer().remove(HEAT)); return true;
    }
    public static boolean sameForMerge(ItemStack target, ItemStack source, World world) {
        return sameForMerge(target, source, world.getGameTime());
    }
    private static boolean sameForMerge(ItemStack target, ItemStack source, long ticks) {
        if (target == null || source == null || target.isEmpty() || source.isEmpty() || hot(expiry(target), ticks) != hot(expiry(source), ticks)) return false;
        ItemStack first = target.asOne(), second = source.asOne();
        SkewerData.stripMergeIgnored(first); SkewerData.stripMergeIgnored(second);
        first.editMeta(meta -> meta.getPersistentDataContainer().remove(HEAT)); second.editMeta(meta -> meta.getPersistentDataContainer().remove(HEAT));
        return first.isSimilar(second);
    }
    public static Merge merge(ItemStack target, ItemStack carried, World world) {
        long now = world.getGameTime();
        if (!sameForMerge(target, carried, now)) return null;
        int moved = Math.min(target.getMaxStackSize() - target.getAmount(), carried.getAmount());
        if (moved <= 0) return new Merge(target.clone(), carried.clone(), 0);
        ItemStack result = target.clone(), remainder = carried.clone();
        if (hot(expiry(target), now)) {
            long heat = HotFoodRules.averageHeat(remaining(expiry(target), now), target.getAmount(), remaining(expiry(carried), now), moved);
            heat(result, Math.addExact(now, heat));
        }
        result.add(moved); remainder.subtract(moved); return new Merge(result, remainder, moved);
    }
}
