package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import net.kaleidoscope.lib.api.client.ClientPayload;
import net.kaleidoscope.lib.api.client.ClientPayloads;
import net.kaleidoscope.lib.api.client.EffectHudPacket;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Client packets remain source-scoped. Vanilla clients share one bar in Lib's content runtime. */
public final class EffectHud implements AutoCloseable {
    private record Row(Player player, BossBar bar, Map<EffectHud, Collection<Entry>> sources) {}
    private record Entry(String id,int ticks,int level) { }
    private record Client(Player player, String channel, int lastSent) {
        boolean timed() { return !channel.equals(EffectHudPacket.CHANNEL); }
    }
    private static final List<String> CHANNELS = List.of(EffectHudPacket.CAMERA_CHANNEL,
            EffectHudPacket.TIMED_CHANNEL, EffectHudPacket.CHANNEL);

    private static String preferredChannel(Player player) {
        var channels = player.getListeningPluginChannels();
        for (String channel : CHANNELS) if (channels.contains(channel)) return channel;
        return null;
    }
    private static final int HEARTBEAT_TICKS = 100;
    private final EffectModule plugin;
    private final java.util.function.Function<String, Component> icons;
    private final BossBar.Color barColor;
    private static final Map<UUID, Row> ROWS = new ConcurrentHashMap<>();
    private final Map<UUID,Client> clients = new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private final Set<Player> pendingChannels=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    public EffectHud(EffectModule plugin) {
        this(plugin, EffectHud::icon);
    }
    EffectHud(EffectModule plugin, java.util.function.Function<String, Component> icons) {
        this.plugin = plugin;
        this.icons = icons;
        String configured = plugin.owner().getConfig().getString("effect-bossbar-color", "yellow");
        BossBar.Color color;
        try {
            color = BossBar.Color.valueOf(configured.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalidColor) {
            plugin.getLogger().warning("Invalid effect-bossbar-color in KaleidoscopeLib config: " + configured + ". Using yellow.");
            color = BossBar.Color.YELLOW;
        }
        this.barColor = color;
    }
    public void update(Player player,LivingEffects primary,LivingEffects shared){
        try{updateOwned(player,primary,shared);}catch(RuntimeException|LinkageError error){report(error);}
    }
    public boolean clientCamera(Player player) {
        Client client = clients.get(player.getUniqueId());
        return client != null && client.player == player && client.timed();
    }

    public void channelChanged(Player player, String channel) {
        if (closed || !CHANNELS.contains(channel)) return;
        var id = player.getUniqueId();
        if (!clients.containsKey(id) && !hasBar(player)) return;
        // Fabric can announce multiple channels in the same registration packet.
        if(!pendingChannels.add(player))return;
        try {
            if(net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
                pendingChannels.remove(player);
                if(closed || !player.isOnline())return;
                var client=clients.get(id);
                if(client!=null && client.player==player && client.channel.equals(preferredChannel(player)))return;
                if(client!=null || hasBar(player))plugin.refreshEffectHud(player);
            }, ()->pendingChannels.remove(player))==null)pendingChannels.remove(player);
        } catch(RuntimeException failure) {
            pendingChannels.remove(player);
            throw failure;
        }
    }

    public void heartbeat(Player player, LivingEffects primary, LivingEffects shared) {
        var client = clients.get(player.getUniqueId());
        if (client != null && client.player == player && client.timed()) {
            int elapsed = player.getTicksLived() - client.lastSent;
            if (elapsed >= 0 && elapsed < HEARTBEAT_TICKS
                    && client.channel.equals(preferredChannel(player))) return;
        }
        update(player, primary, shared);
    }
    private void updateOwned(Player player,LivingEffects primary,LivingEffects shared){
        if(closed || !plugin.owner().isEnabled() || !Bukkit.isOwnedByCurrentRegion(player) || !player.isOnline())return;
        var entries=new TreeMap<String,Entry>();
        for(var effects:Arrays.asList(primary,shared))if(effects!=null)effects.durations(player).forEach((id,ticks)->entries.put(id,new Entry(id,ticks,effects.amplifier(player,id))));
        if(entries.isEmpty()){remove(player);return;}
        String channel = preferredChannel(player);
        if (channel != null) {
            var snapshot = entries.values().stream().filter(entry -> entry.ticks > 0)
                    .map(entry -> new EffectHudPacket.Effect(entry.id, entry.ticks, Math.max(0, entry.level))).toList();
            if (!snapshot.isEmpty() && send(player, channel, snapshot)) {
                clients.put(player.getUniqueId(), new Client(player, channel, player.getTicksLived()));
                removeBar(player);
                return;
            }
        }
        forgetClient(player);
        updateBar(player, entries.values());
    }

    private boolean hasBar(Player player) {
        Row row = ROWS.get(player.getUniqueId());
        return row != null && row.player == player && row.sources.containsKey(this);
    }

    private void updateBar(Player player, Collection<Entry> entries) {
        var id = player.getUniqueId();
        var before = ROWS.get(id);
        if (before != null && before.player != player) before = null;
        if (entries.isEmpty() && (before == null || !before.sources.containsKey(this))) return;
        Map<EffectHud, Collection<Entry>> sources = before == null ? new HashMap<>() : new HashMap<>(before.sources);
        if (entries.isEmpty()) sources.remove(this);
        else sources.put(this, List.copyOf(entries));
        if (sources.isEmpty()) {
            if (ROWS.remove(id, before)) player.hideBossBar(before.bar);
            return;
        }

        var merged = new TreeMap<String, Entry>();
        for (var source : sources.values()) for (var entry : source) {
            merged.merge(entry.id, entry, (a, b) -> a.level == b.level
                    ? (a.ticks >= b.ticks ? a : b) : (a.level > b.level ? a : b));
        }
        Component title = Component.empty().insertion("dirges_kaleidoscope:effect_hud/v1");
        var gap = Component.text(merged.size() > 5 ? " " : "   ");
        boolean first = true;
        for (var entry : merged.values()) {
            if (!first) title = title.append(gap);
            first = false;
            String level = entry.level > 0 ? (entry.level + 1) + " " : "";
            title = title.append(icons.apply(entry.id).insertion("dirges_kaleidoscope:status_effect/v1/" + entry.id + "/" + entry.level))
                    .append(Component.text(" " + level + time(entry.ticks), NamedTextColor.WHITE));
        }
        if (closed && !entries.isEmpty()) return;
        BossBar bar = before == null ? BossBar.bossBar(title, 0, barColor, BossBar.Overlay.PROGRESS) : before.bar;
        var next = new Row(player, bar, Map.copyOf(sources));
        ROWS.put(id, next);
        if (before == null) player.showBossBar(bar);
        else if (!bar.name().equals(title)) bar.name(title);
    }

    static Key imageKey(String id) {
        Key effect = Key.of(id);
        return Key.of(effect.namespace(), "status/" + effect.namespace() + "/" + effect.value());
    }

    private static Component icon(String id) {
        var image = CraftEngine.instance().fontManager().bitmapImageById(imageKey(id));
        if (image.isPresent()) {
            var bitmap = image.get();
            return Component.text(new String(Character.toChars(bitmap.codepointAt(0, 0))))
                    .font(net.kyori.adventure.key.Key.key(bitmap.font().asString())).color(NamedTextColor.WHITE);
        }
        return EffectTooltipText.name(id).color(NamedTextColor.WHITE);
    }
    static String time(int ticks){long seconds=Math.max(0L,ticks)/20;if(seconds>=86400)return seconds/86400+"d "+seconds%86400/3600+"h";if(seconds>=3600)return seconds/3600+":"+two(seconds%3600/60)+":"+two(seconds%60);return seconds/60+":"+two(seconds%60);}
    private static String two(long value){return value<10?"0"+value:Long.toString(value);}
    private void report(Throwable error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Effect HUD update failed; gameplay effects remain active",error);}
    private boolean send(Player player, String channel, List<EffectHudPacket.Effect> effects) {
        try {
            Integer tick = channel.equals(EffectHudPacket.CHANNEL) ? null : player.getTicksLived();
            Float strength = channel.equals(EffectHudPacket.CAMERA_CHANNEL) ? plugin.tipsyStrength() : null;
            var packet = new EffectHudPacket(plugin.namespace(), effects, tick, strength);
            ClientPayloads.send(plugin, player, new ClientPayload(channel, packet.encode()));
            return true;
        } catch (java.io.IOException | RuntimeException | LinkageError error) {
            report(error);
            return false;
        }
    }

    private void removeBar(Player player) {
        if (!hasBar(player)) return;
        try {
            if (Bukkit.isOwnedByCurrentRegion(player)) {
                updateBar(player, List.of());
            } else {
                var owner = net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
                if (owner != null && owner.isEnabled()) {
                    net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player)
                            .run(owner, task -> updateBar(player, List.of()), null);
                }
            }
        } catch (RuntimeException | LinkageError error) { report(error); }
    }
    private Client forgetClient(Player player) {
        var client = clients.get(player.getUniqueId());
        return client != null && client.player == player && clients.remove(player.getUniqueId(), client) ? client : null;
    }
    public void remove(Player player){
        pendingChannels.remove(player);
        removeBar(player);
        Client client = forgetClient(player);
        if (client != null && plugin.owner().isEnabled() && Bukkit.isOwnedByCurrentRegion(player) && player.isOnline()
                && player.getListeningPluginChannels().contains(client.channel)) send(player, client.channel, List.of());
    }
    @Override public void close(){
        closed = true;
        pendingChannels.clear();
        if (!plugin.owner().isEnabled()) {
            // The whole host is stopping. Never rebuild another module's icons during shutdown.
            clients.clear();
            for (var row : ROWS.values()) {
                if (ROWS.remove(row.player.getUniqueId(), row) && Bukkit.isOwnedByCurrentRegion(row.player)) {
                    try { row.player.hideBossBar(row.bar); }
                    catch (RuntimeException | LinkageError error) { report(error); }
                }
            }
            return;
        }
        for (var row : ROWS.values()) {
            if (row.sources.containsKey(this)) removeBar(row.player);
        }
        for (Client client : List.copyOf(clients.values())) remove(client.player);
    }
}
