package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class MolotovListener implements Listener {
    private final KaleidoscopeTavernPlugin plugin;
    private final Set<UUID> throwing = ConcurrentHashMap.newKeySet();
    public MolotovListener(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void release(PlayerStopUsingItemEvent event) {
        if (!Items.id(event.getItem()).equals("kaleidoscope_tavern:molotov") || !MolotovTrajectory.canThrow(event.getTicksHeldFor())) return;
        var player = event.getPlayer();
        if (!throwing.add(player.getUniqueId())) return;
        try {
            var hand = player.getActiveItemHand();
            var original = event.getItem().clone();
            var result = plugin.molotovs().launch(player, event.getItem(), () -> player.getInventory().getItem(hand).equals(original));
            if (!result.launched()) return;
            if (result.consume()) Items.consume(player, player.getInventory().getItem(hand));
            player.getWorld().playSound(player.getLocation(), "minecraft:entity.snowball.throw", org.bukkit.SoundCategory.PLAYERS, .5f,
                    .4f / (ThreadLocalRandom.current().nextFloat() * .4f + .8f));
        } finally { throwing.remove(player.getUniqueId()); }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void timeout(PlayerItemConsumeEvent event) { if (Items.id(event.getItem()).equals("kaleidoscope_tavern:molotov")) event.setCancelled(true); }
}
