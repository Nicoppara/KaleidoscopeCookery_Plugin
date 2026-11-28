package net.kaleidoscope.cookery.stockpot;

import org.bukkit.Location;
import org.bukkit.entity.Interaction;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class StockpotLidHits implements Listener {
    private final Map<UUID, StockpotController> pots = new HashMap<>();

    Interaction add(Location location, StockpotController pot) {
        Interaction entity = location.getWorld().spawn(location, Interaction.class, hit -> {
            hit.setInteractionWidth(.52f);
            hit.setInteractionHeight(.75f);
            hit.setPersistent(false);
        });
        pots.put(entity.getUniqueId(), pot);
        return entity;
    }

    void remove(Interaction hit) {
        pots.remove(hit.getUniqueId());
        hit.remove();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction hit)) {
            return;
        }
        StockpotController pot = pots.get(hit.getUniqueId());
        if (pot == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND && pot.closeLid(event.getPlayer())) {
            event.getPlayer().swingMainHand();
        }
    }

    public void clear() {
        for (StockpotController pot : pots.values().toArray(StockpotController[]::new)) {
            pot.removeLidHit();
        }
    }
}
