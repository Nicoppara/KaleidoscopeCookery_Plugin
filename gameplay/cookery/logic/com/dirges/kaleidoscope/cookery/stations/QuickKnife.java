package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.interaction.ItemMatcher;
import com.dirges.kaleidoscope.cookery.kitchen.ChoppingBoardKnives;
import java.util.List;
import java.util.Random;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.GameMode;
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
import org.bukkit.inventory.meta.Repairable;

/** CE knives share their vanilla base item with swords. Scope the extra offers to actual knives. */
public final class QuickKnife implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("kaleidoscopecookery", "quick_knife");
    public static final NamespacedKey SWEEP = new NamespacedKey("kaleidoscopecookery", "sweep");

    private static NamespacedKey toolKey(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        var id = ItemStackUtils.wrap(stack).id().asString();
        if (id.equals("kaleidoscopecookery:sickle")) return SWEEP;
        return knife(stack) ? ID : null;
    }

    private static final ItemMatcher KNIVES = ItemMatcher.of(List.of("#kaleidoscopecookery:kitchen_knife"));

    static int advance(int stage, int maximum, int level) {
        return (int) Math.min(maximum, (long) stage + (1 << Math.clamp(level, 0, 2)));
    }

    public static int level(ItemStack item) {
        Enchantment enchantment = Registry.ENCHANTMENT.get(ID);
        return enchantment == null || item == null ? 0 : item.getEnchantmentLevel(enchantment);
    }

    private static boolean knife(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        var item = ItemStackUtils.wrap(stack);
        return KNIVES.matches(item) || ChoppingBoardKnives.instance().isKnife(item);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void prepare(PrepareItemEnchantEvent event) {
        var key = toolKey(event.getItem());
        if (key == null) return;
        Enchantment enchantment = Registry.ENCHANTMENT.get(key);
        if (enchantment == null) return;
        // A stable roll for this player's seed keeps taking a knife out and replacing it from rerolling offers.
        var random = new Random(event.getEnchanter().getEnchantmentSeed());
        for (var offer : event.getOffers()) {
            if (offer == null || random.nextInt(4) != 0) continue;
            offer.setEnchantment(enchantment);
            offer.setEnchantmentLevel(key == SWEEP ? Math.min(3, 1 + offer.getCost() / 11) : offer.getCost() >= 11 ? 2 : 1);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void enchant(EnchantItemEvent event) {
        var hint = event.getEnchantmentHint();
        if (hint != null && hint.getKey().equals(toolKey(event.getItem()))) {
            event.getEnchantsToAdd().put(hint, Math.clamp(event.getLevelHint(), 1, hint.getMaxLevel()));
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void anvil(PrepareAnvilEvent event) {
        var view = event.getView();
        var left = event.getInventory().getFirstItem();
        var right = event.getInventory().getSecondItem();
        var key = toolKey(left);
        if (right == null || key == null || left.getAmount() != 1) return;
        Enchantment enchantment = Registry.ENCHANTMENT.get(key);
        if (enchantment == null) return;
        var rightMeta = right.getItemMeta();
        boolean book = rightMeta instanceof EnchantmentStorageMeta;
        if (!book && (!key.equals(toolKey(right)) || !ItemStackUtils.wrap(left).id().equals(ItemStackUtils.wrap(right).id()))) return;
        int incoming = book ? ((EnchantmentStorageMeta) rightMeta).getStoredEnchantLevel(enchantment) : right.getEnchantmentLevel(enchantment);
        if (incoming <= 0) return;
        int current = left.getEnchantmentLevel(enchantment);
        int combined = Math.min(enchantment.getMaxLevel(), current == incoming ? current + 1 : incoming);
        if (combined <= current) return;

        ItemStack nativeResult = event.getResult();
        if (nativeResult != null && !nativeResult.isEmpty() && !knife(nativeResult)) return;
        boolean merge = nativeResult != null && !nativeResult.isEmpty();
        ItemStack result = (merge ? nativeResult : left).clone();
        int cost = Math.max(0, view.getRepairCost());
        if (!merge) {
            int a = left.getItemMeta() instanceof Repairable meta ? meta.getRepairCost() : 0;
            int b = rightMeta instanceof Repairable meta ? meta.getRepairCost() : 0;
            cost = Math.clamp((long) a + b, 0, Integer.MAX_VALUE);
            if (result.getItemMeta() instanceof Repairable meta) {
                meta.setRepairCost(Math.clamp(2L * Math.max(a, b) + 1, 0, Integer.MAX_VALUE));
                result.setItemMeta(meta);
            }
        }
        cost = Math.clamp((long) cost + combined, 1, Integer.MAX_VALUE);
        if (cost >= view.getMaximumRepairCost() && view.getPlayer().getGameMode() != GameMode.CREATIVE) return;
        result.addUnsafeEnchantment(enchantment, combined);
        view.setRepairCost(cost);
        view.setRepairItemCountCost(1);
        event.setResult(result);
    }
}
