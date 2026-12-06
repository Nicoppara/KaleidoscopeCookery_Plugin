package net.kaleidoscope.cookery.item.listener;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import net.kaleidoscope.cookery.item.FruitSkewer;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class FruitSkewerListener implements Listener {
    private static final NamespacedKey KNOCKBACK = new NamespacedKey("kaleidoscopecookery", "skewer_knockback");
    private static final Attribute ATTACK_KNOCKBACK = knockbackAttribute();

    private static Attribute knockbackAttribute() {
        Attribute current = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("attack_knockback"));
        return current != null ? current : Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.attack_knockback"));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var inventory = event.getPlayer().getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (upgrade(stack)) inventory.setItem(slot, stack);
        }
    }

    @EventHandler
    public void onSlotChange(PlayerInventorySlotChangeEvent event) {
        var inventory = event.getPlayer().getInventory();
        int slot = event.getSlot();
        if (slot < 0 || slot >= inventory.getSize() || !event.getNewItemStack().hasItemMeta()) return;
        ItemStack stack = inventory.getItem(slot);
        if (event.getNewItemStack().equals(stack) && upgrade(stack)) inventory.setItem(slot, stack);
    }

    // Issued 1.4.0 skewers retain their name, enchantments, custom modifiers and other server data.
    private static boolean upgrade(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        Key id = CraftEngineItems.getCustomItemId(stack);
        boolean candied = FruitSkewer.isCandied(id);
        if (!candied && !FruitSkewer.CATERPILLAR.raw().equals(id)) return false;
        ItemMeta meta = stack.getItemMeta();
        var current = ATTACK_KNOCKBACK == null ? null : meta.getAttributeModifiers(ATTACK_KNOCKBACK);
        boolean missingKnockback = candied && ATTACK_KNOCKBACK != null
                && (current == null || current.stream().noneMatch(mod -> mod.getKey().equals(KNOCKBACK)));
        if (!missingKnockback && meta.hasFood() && meta.hasItemName()) return false;
        var fresh = InventoryUtils.createOrEmpty(id);
        if (fresh.isEmpty()) return false;
        var defaults = ItemStackUtils.getBukkitStack(fresh).getItemMeta();
        boolean changed = false;
        if (missingKnockback) {
            var modifiers = defaults.getAttributeModifiers(ATTACK_KNOCKBACK);
            if (modifiers != null) {
                for (var modifier : modifiers) {
                    if (modifier.getKey().equals(KNOCKBACK)) changed |= meta.addAttributeModifier(ATTACK_KNOCKBACK, modifier);
                }
            }
        }
        if (!meta.hasFood() && defaults.hasFood()) {
            meta.setFood(defaults.getFood());
            changed = true;
        }
        if (!meta.hasItemName() && defaults.hasItemName()) {
            meta.itemName(defaults.itemName());
            changed = true;
        }
        return changed && stack.setItemMeta(meta);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != DamageCause.ENTITY_ATTACK || event.getFinalDamage() <= 0
                || !(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity target)) return;
        var stack = player.getInventory().getItemInMainHand();
        if (stack.isEmpty()) return;
        var key = BukkitItemManager.instance().wrap(stack).id();
        if (FruitSkewer.GLOW_BERRY.candied().equals(key)) target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
        else if (FruitSkewer.CATERPILLAR.candied().equals(key)) target.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 300, 0));
    }
}
