package net.kaleidoscope.cookery.item.listener;

import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class HamBatListener implements Listener {
    private static final Key HAM_BAT = Key.of("kaleidoscopecookery:hercules_ham_bat");
    private final Map<UUID, Integer> readyAt = new ConcurrentHashMap<>();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != DamageCause.ENTITY_ATTACK || event.getFinalDamage() <= 0
                || !(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity target)
                || !HAM_BAT.equals(CraftEngineItems.getCustomItemId(player.getInventory().getItemInMainHand()))) return;
        int tick = org.bukkit.Bukkit.getCurrentTick();
        UUID id = player.getUniqueId();
        if (readyAt.getOrDefault(id, tick) - tick > 0) return;
        readyAt.put(id, tick + 200);
        double yaw = Math.toRadians(player.getLocation().getYaw());
        target.knockback(4.0, Math.sin(yaw), -Math.cos(yaw));
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.8f, 0.85f);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.7f);
        player.setSaturation(0);
        player.setFoodLevel(Math.max(0, player.getFoodLevel() - 5));
        player.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 900, 2));
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        readyAt.remove(event.getPlayer().getUniqueId());
    }
}
