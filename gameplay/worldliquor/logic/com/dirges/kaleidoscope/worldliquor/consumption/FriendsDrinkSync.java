package com.dirges.kaleidoscope.worldliquor.consumption;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.api.client.ClientPayload;
import net.kaleidoscope.lib.api.client.ClientPayloads;
import net.kaleidoscope.lib.api.client.FriendsDrinkPacket;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.*;

/** Entity owners publish immutable snapshots. Each subscriber runs the distance check on its own region. */
final class FriendsDrinkSync implements Listener, AutoCloseable {
    private static final String CHANNEL = FriendsDrinkPacket.CHANNEL;
    private static final int PERIOD = FriendsDrinkPacket.INTERVAL;
    private static final int RANGE = FriendsDrinkPacket.RANGE;
    private final AddonPlugin plugin;
    private final Map<UUID, Source> sources = new ConcurrentHashMap<>();
    private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> populated = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private ScheduledTask heartbeat;

    record Source(UUID world, double x, double y, double z, int id, int duration, long updated) {
        boolean visible(UUID dimension, double px, double py, double pz) {
            if (!world.equals(dimension)) return false;
            double dx = x - px, dy = y - py, dz = z - pz;
            return dx * dx + dy * dy + dz * dz <= RANGE * RANGE;
        }
    }

    FriendsDrinkSync(AddonPlugin plugin) { this.plugin = plugin; }

    void start() {
        plugin.context().registerListener(this);
        // Also cover a module restart while the connection remains open.
        for (var player : Bukkit.getOnlinePlayers()) ModuleTasks.entity(player).run(plugin, task -> {
            if (!closed && ClientProtocol.supports(player.getListeningPluginChannels(), CHANNEL)) viewers.add(player.getUniqueId());
        }, null);
        heartbeat = ModuleTasks.global().runAtFixedRate(plugin, task -> publish(), PERIOD, PERIOD);
    }

    @EventHandler public void subscribe(PlayerRegisterChannelEvent event) {
        if (ClientProtocol.multiplexed(event.getChannel())) viewers.add(event.getPlayer().getUniqueId());
    }
    @EventHandler public void unsubscribe(PlayerUnregisterChannelEvent event) {
        if (ClientProtocol.multiplexed(event.getChannel())) forget(event.getPlayer().getUniqueId());
    }
    @EventHandler public void quit(PlayerQuitEvent event) { forget(event.getPlayer().getUniqueId()); }
    private void forget(UUID viewer) { viewers.remove(viewer); populated.remove(viewer); }

    void update(LivingEntity entity, int duration) {
        if (closed || entity instanceof Player) return;
        var id = entity.getUniqueId();
        if (duration <= 0 || entity.isDead()) { sources.remove(id); return; }
        var at = entity.getLocation();
        sources.put(id, new Source(entity.getWorld().getUID(), at.getX(), at.getY(), at.getZ(),
                entity.getEntityId(), duration, Bukkit.getCurrentTick()));
    }

    void remove(LivingEntity entity) { sources.remove(entity.getUniqueId()); }

    private void publish() {
        if (closed || sources.isEmpty() && populated.isEmpty()) return;
        long now = Bukkit.getCurrentTick();
        sources.values().removeIf(source -> (int) (now - source.updated) > 3 * PERIOD);
        if (viewers.isEmpty()) return;
        var snapshot = List.copyOf(sources.values());
        for (var id : viewers) {
            if (snapshot.isEmpty() && !populated.contains(id)) continue;
            var player = Bukkit.getPlayer(id);
            if (player == null) { forget(id); continue; }
            ModuleTasks.entity(player).run(plugin, task -> deliver(player, snapshot), null);
        }
    }

    private void deliver(Player player, List<Source> snapshot) {
        if (closed || !player.isOnline() || !ClientProtocol.supports(player.getListeningPluginChannels(), CHANNEL)) return;
        var viewer = player.getUniqueId();
        var at = player.getLocation();
        var world = player.getWorld().getUID();
        List<FriendsDrinkPacket.Target> targets = null;
        for (var source : snapshot) {
            if (!source.visible(world,at.getX(),at.getY(),at.getZ())) continue;
            if (targets == null) targets = new ArrayList<>();
            targets.add(new FriendsDrinkPacket.Target(source.id, source.duration));
            if (targets.size() == FriendsDrinkPacket.MAX_TARGETS) break;
        }
        if (targets == null && !populated.contains(viewer)) return;
        var packet = new FriendsDrinkPacket(targets == null ? List.of() : targets);
        ClientPayloads.send(plugin, player, new ClientPayload(CHANNEL,packet.encode()));
        if (targets == null) populated.remove(viewer); else populated.add(viewer);
    }

    @Override public void close() {
        closed = true;
        if (heartbeat != null) heartbeat.cancel();
        sources.clear();
        populated.clear();
        viewers.clear();
    }
}
