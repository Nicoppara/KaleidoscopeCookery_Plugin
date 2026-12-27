package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Survival-safe creative flight handler for {@code kaleidoscope_world_liquor:creative_flight}.
 * Servers can opt out with {@code world_liquor.creative_flight_enabled: false}.
 */
final class CreativeFlight implements Listener, AutoCloseable {
    static final String EFFECT = "kaleidoscope_world_liquor:creative_flight";
    static final String CONFIG_KEY = "world_liquor.creative_flight_enabled";
    static final int COLOR = 8900346;

    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    // Tracks ONLY players whose allowFlight was granted by this effect; never touches Creative/Spectator or pre-existing flight.
    private record FlightSpeed(float original, float applied) {}
    private final java.util.Map<UUID, FlightSpeed> granted = new ConcurrentHashMap<>();
    private volatile float speed = 0.01f;

    void configure(double multiplier) {
        if (!(multiplier > 0 && multiplier <= 1) || (float) (0.1 * multiplier) == 0) {
            throw new IllegalArgumentException("creative_flight speed-multiplier must be in (0, 1]");
        }
        speed = (float) (0.1 * multiplier);
    }
    private final Set<UUID> notifiedDisabled = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    CreativeFlight(AddonPlugin plugin, WorldLiquorEffectManager effects) {
        this.plugin = plugin;
        this.effects = effects;
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this);
    }

    boolean enabled() {
        return plugin.getConfig().getBoolean(CONFIG_KEY, true);
    }

    private static boolean naturallyFlies(Player player) {
        GameMode mode = player.getGameMode();
        return mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR;
    }

    void changed(LivingEntity entity) {
        if (!(entity instanceof Player player) || !Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        UUID id = player.getUniqueId();
        boolean active = !closed && player.isOnline() && !player.isDead() && effects.effectLevel(player, EFFECT) >= 0;
        if (!active) {
            notifiedDisabled.remove(id);
            revoke(player);
            return;
        }
        if (!enabled()) {
            revoke(player);
            if (notifiedDisabled.add(id)) {
                player.sendMessage(Component.translatable("message.kaleidoscope_world_liquor.creative_flight.disabled")
                        .fallback("服务器当前未开启「那个，我也想喝喝看」的创造飞行能力。")
                        .color(NamedTextColor.GRAY));
            }
            return;
        }
        notifiedDisabled.remove(id);
        if (naturallyFlies(player)) {
            restoreSpeed(player, granted.remove(id));
            return;
        }
        var grant = granted.get(id);
        if (grant != null) {
            float target = speed;
            if (grant.applied() != target && player.getFlySpeed() == grant.applied()) {
                player.setFlySpeed(target);
                granted.put(id, new FlightSpeed(grant.original(), target));
            }
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
            }
            return;
        }
        // Never adopt or later revoke flight that the player already had from another plugin/permission.
        if (player.getAllowFlight()) {
            return;
        }
        float target = speed;
        granted.put(id, new FlightSpeed(player.getFlySpeed(), target));
        player.setFlySpeed(target);
        player.setAllowFlight(true);
    }

    void tick(LivingEntity entity) {
        if (!(entity instanceof Player player) || !Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        UUID id = player.getUniqueId();
        if (!granted.containsKey(id)) {
            return;
        }
        if (closed || !enabled() || !player.isOnline() || player.isDead() || effects.effectLevel(player, EFFECT) < 0) {
            revoke(player);
            return;
        }
        if (naturallyFlies(player)) {
            restoreSpeed(player, granted.remove(id));
        }
    }

    void departed(LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return;
        }
        notifiedDisabled.remove(player.getUniqueId());
        revoke(player);
    }

    void changedWorld(Player player) {
        if (player == null) {
            return;
        }
        // Safely revoke temporary flight on world change so flight can never leak across world rules.
        if (granted.containsKey(player.getUniqueId())) {
            revoke(player);
            if (!closed && Bukkit.isOwnedByCurrentRegion(player) && effects.has(player, EFFECT)) {
                effects.clear(player, EFFECT);
            }
        }
        notifiedDisabled.remove(player.getUniqueId());
    }

    void reloadConfig() {
        if (closed || !plugin.isEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            SafeScheduler.runEntity(plugin, player, () -> {
                if (!closed && player.isOnline()) {
                    changed(player);
                }
            });
        }
    }

    private void revoke(Player player) {
        FlightSpeed previous = granted.remove(player.getUniqueId());
        if (previous != null) clearFlight(player, previous);
    }

    private void restoreSpeed(Player player, FlightSpeed previous) {
        // Leave subsequent flight changes made by other plugins intact.
        if (previous != null && player.getFlySpeed() == previous.applied()) player.setFlySpeed(previous.original());
    }

    private void clearFlight(Player player, FlightSpeed previous) {
        restoreSpeed(player, previous);
        if (!naturallyFlies(player)) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        notifiedDisabled.remove(player.getUniqueId());
        revoke(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        notifiedDisabled.remove(player.getUniqueId());
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            revoke(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        changedWorld(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        GameMode next = event.getNewGameMode();
        if (next == GameMode.CREATIVE || next == GameMode.SPECTATOR) {
            // Relinquish ownership so we never strip Creative/Spectator flight later.
            restoreSpeed(player, granted.remove(player.getUniqueId()));
        }
    }

    @Override
    public void close() {
        closed = true;
        HandlerList.unregisterAll(this);
        for (UUID id : Set.copyOf(granted.keySet())) {
            FlightSpeed previous = granted.remove(id);
            if (previous == null) {
                continue;
            }
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                continue;
            }
            if (Bukkit.isOwnedByCurrentRegion(player) || Bukkit.isStopping()) {
                clearFlight(player, previous);
            } else {
                // On Folia reload/disable while server is still running, revoke on the entity's owning region.
                org.bukkit.plugin.Plugin owner = Bukkit.getPluginManager().getPlugin("CraftEngine");
                if (owner != null && owner.isEnabled()) {
                    SafeScheduler.runEntity(owner, player, () -> clearFlight(player, previous));
                } else {
                    clearFlight(player, previous);
                }
            }
        }
        granted.clear();
        notifiedDisabled.clear();
    }
}
