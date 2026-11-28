package net.kaleidoscope.cookery.stockpot;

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

public final class StockpotTargets implements Listener {
    private final Map<Integer, Target> targets = new HashMap<>();

    Interaction add(Location location, StockpotController pot, boolean lid, float width, float height) {
        Interaction hit = location.getWorld().spawn(location, Interaction.class, entity -> {
            entity.setInteractionWidth(width);
            entity.setInteractionHeight(height);
            // 原版客户端将命中的右键交给实体，水桶不再执行方块放置预测
            entity.setResponsive(true);
            entity.setPersistent(false);
        });
        targets.put(hit.getEntityId(), new Target(pot, lid));
        return hit;
    }

    void remove(Interaction hit) {
        targets.remove(hit.getEntityId());
        hit.remove();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction hit)) {
            return;
        }
        Target target = targets.get(hit.getEntityId());
        if (target == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        var player = BukkitAdaptor.adapt(event.getPlayer());
        if (player != null) {
            target.pot.useTarget(player, target.lid);
        }
    }

    public void clear() {
        for (Target target : targets.values().toArray(Target[]::new)) {
            target.pot.removeTargets();
        }
    }

    private record Target(StockpotController pot, boolean lid) {}
}
