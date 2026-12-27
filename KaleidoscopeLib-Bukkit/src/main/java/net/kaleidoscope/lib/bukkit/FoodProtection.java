package net.kaleidoscope.lib.bukkit;

import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerItemConsumeEvent;

final record FoodProtection(ProtectionService protection, CraftEngineBridge items) implements Listener {
    static boolean managed(String id) {
        int separator = id.indexOf(':');
        if (separator < 1) return false;
        return switch (id.substring(0, separator)) {
            case "kaleidoscopecookery", "kaleidoscope_grilling", "kaleidoscope_tavern", "kaleidoscope_chinesefood",
                    "kaleidoscope_nether", "kaleidoscope_end", "kaleidoscope_world_liquor", "kaleidoscope_twilight", "smc" -> true;
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void consume(PlayerItemConsumeEvent event) {
        if (!items.ready()) return;
        String id = items.itemId(event.getItem()).orElse("");
        if (!managed(id)) return;
        var player = event.getPlayer();
        if (!protection.allowed(player, ProtectionService.Action.CONSUME, player.getLocation()))
            event.setCancelled(true);
    }
}
