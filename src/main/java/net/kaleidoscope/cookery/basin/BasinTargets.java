package net.kaleidoscope.cookery.basin;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Interaction;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;

public final class BasinTargets implements Listener {
    private record Target(Interaction entity, BasinController basin) {}

    private final Map<Integer, Target> lids = new HashMap<>();

    Interaction add(Location location, BasinController basin) {
        Interaction hit = location.getWorld().spawn(location, Interaction.class, entity -> {
            entity.setInteractionWidth(.40f);
            entity.setInteractionHeight(.26f);
            entity.setResponsive(true);
            entity.setPersistent(false);
        });
        lids.put(hit.getEntityId(), new Target(hit, basin));
        return hit;
    }

    void remove(Interaction hit) {
        lids.remove(hit.getEntityId());
        hit.remove();
    }

    public void clear() {
        lids.values().forEach(target -> target.entity().remove());
        lids.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction hit)) {
            return;
        }
        Target target = lids.get(hit.getEntityId());
        if (target == null) {
            return;
        }
        event.setCancelled(true);
        var viewer = event.getPlayer();
        if (event.getHand() == EquipmentSlot.HAND && viewer.getGameMode() != GameMode.SPECTATOR
                && target.basin().canInteract(viewer)) {
            var player = BukkitAdaptor.adapt(viewer);
            if (player != null) {
                target.basin().closeFromLid(player);
            }
        }
    }
}
