package net.kaleidoscope.cookery.item;

import net.kaleidoscope.cookery.api.ChoppingBoardKnives;
import net.kaleidoscope.cookery.api.ItemTags;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.core.util.Key;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

public final class KitchenEnchantments implements Listener {
    public static final NamespacedKey QUICK =
            new NamespacedKey("kaleidoscopecookery", "quick_knife");
    public static final NamespacedKey SWEEP = new NamespacedKey("kaleidoscopecookery", "sweep");
    private static final Key SICKLES = Key.of("kaleidoscopecookery:range_harvest_tool");

    public static int level(ItemStack stack, NamespacedKey key) {
        Enchantment enchant = Registry.ENCHANTMENT.get(key);
        return stack == null || enchant == null
                ? 0
                : Math.clamp(stack.getEnchantmentLevel(enchant), 0, enchant.getMaxLevel());
    }

    private static Enchantment forTool(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        var item = BukkitItemManager.instance().wrap(stack);
        if (ChoppingBoardKnives.instance().isKnife(item)
                || ItemTags.instance().matches(Key.of("kaleidoscopecookery:kitchen_knife"), item))
            return Registry.ENCHANTMENT.get(QUICK);
        return ItemTags.instance().matches(SICKLES, item) ? Registry.ENCHANTMENT.get(SWEEP) : null;
    }

    @EventHandler(ignoreCancelled = true)
    public void prepare(PrepareItemEnchantEvent e) {
        Enchantment enchant = forTool(e.getItem());
        if (enchant == null) return;
        // Keep the first two vanilla offers. The third offer exposes the kitchen enchantment at the
        // table.
        var offer = e.getOffers()[2];
        if (offer == null) return;
        offer.setEnchantment(enchant);
        offer.setEnchantmentLevel(Math.min(enchant.getMaxLevel(), 1 + offer.getCost() / 12));
    }

    @EventHandler(ignoreCancelled = true)
    public void enchant(EnchantItemEvent e) {
        Enchantment enchant = forTool(e.getItem());
        if (enchant != null && e.whichButton() == 2 && enchant.equals(e.getEnchantmentHint()))
            e.getEnchantsToAdd()
                    .put(enchant, Math.min(enchant.getMaxLevel(), 1 + e.getExpLevelCost() / 12));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void anvil(PrepareAnvilEvent e) {
        var inventory = e.getInventory();
        var result = e.getResult();
        if (result == null || result.getItemMeta() instanceof EnchantmentStorageMeta) return;
        Enchantment allowed = forTool(inventory.getFirstItem());
        for (var key : java.util.List.of(QUICK, SWEEP)) {
            Enchantment enchant = Registry.ENCHANTMENT.get(key);
            if (enchant != null
                    && !enchant.equals(allowed)
                    && result.containsEnchantment(enchant)
                    && level(inventory.getFirstItem(), key) < level(result, key)) {
                result.removeEnchantment(enchant);
                e.setResult(result);
            }
        }
    }
}
