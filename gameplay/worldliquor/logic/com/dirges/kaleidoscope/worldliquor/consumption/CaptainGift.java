package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import com.dirges.kaleidoscope.tavern.drinking.NativeWaterWalking;
import io.netty.buffer.Unpooled;
import com.dirges.kaleidoscope.runtime.compat.MinecraftIdentifiers;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ClientboundCustomPayloadPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.custom.DiscardedPayloadProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Source post-collision water surface, with a connection-scoped opt-in for predicted player movement. */
final class CaptainGift implements Listener, PluginMessageListener, AutoCloseable {
    static final String EFFECT="kaleidoscope_world_liquor:captain_gift";
    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    private final NativeWaterWalking nativeHook;
    private final WaterSurface surface = new WaterSurface();
    static final String CHANNEL = "kaleidoscope_world_liquor:captain_collision_v1";
    private static final Object OFFER = MinecraftIdentifiers.parse(CHANNEL);
    private final ConcurrentHashMap<UUID, Player> offered = new ConcurrentHashMap<>(), capable = new ConcurrentHashMap<>();
    private final Set<UUID> failed=ConcurrentHashMap.newKeySet();
    private final AtomicBoolean bindingFailed=new AtomicBoolean();
    private volatile boolean closed;
    CaptainGift(AddonPlugin plugin,WorldLiquorEffectManager effects) {
        this.plugin=plugin;this.effects=effects;
        nativeHook=new NativeWaterWalking(plugin.getClass().getClassLoader(),this::adjust);
    }
    void start() {
        var server = plugin.getServer();
        server.getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        for (var player : Bukkit.getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> offer(player), null);
    }
    @EventHandler public void join(PlayerJoinEvent event) { offer(event.getPlayer()); }
    private void offer(Player player) {
        if (closed || !player.isOnline()) return;
        BukkitServerPlayer user = BukkitAdaptor.adapt(player);
        if (user == null) return;
        offered.put(player.getUniqueId(), player);
        byte[] empty = new byte[0];
        Object data = DiscardedPayloadProxy.PAPER_PATCH ? empty : Unpooled.wrappedBuffer(empty);
        Object payload = DiscardedPayloadProxy.CONSTRUCTOR.newInstance(OFFER, data);
        CraftEnginePackets.send(user, ClientboundCustomPayloadPacketProxy.INSTANCE.newInstance(payload));
    }
    @Override public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (closed || !CHANNEL.equals(channel) || data.length != 0 || offered.get(player.getUniqueId()) != player) return;
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
            if (!closed && player.isOnline() && offered.get(player.getUniqueId()) == player && capable.put(player.getUniqueId(), player) != player)
                changed(player);
        }, null);
    }
    void changed(LivingEntity entity) {
        UUID id=entity.getUniqueId();
        boolean active = !closed && effects.effectLevel(entity,EFFECT)>=0;
        boolean predicted = !(entity instanceof Player player) || capable.get(id) == player;
        if (!active) failed.remove(id);
        nativeHook.active(id, active && predicted && !bindingFailed.get() && !failed.contains(id));
        if (entity instanceof Player player) {
            if (active && !predicted) surface.update(player);
            else surface.clear(player);
        }
    }

    void tick(Player player) {
        if (!closed && capable.get(player.getUniqueId()) != player) surface.update(player);
    }

    void departed(LivingEntity actor){var id=actor.getUniqueId();nativeHook.active(id,false);failed.remove(id);
        if (actor instanceof Player player) { surface.clear(player); offered.remove(id, player); capable.remove(id, player); }}
    boolean ready(){return !closed&&!bindingFailed.get()&&nativeHook.ready();}
    @SuppressWarnings("removal") private Object adjust(Object nativeActor,Object original) {
        if(closed||bindingFailed.get()||!plugin.isEnabled())return original;
        LivingEntity entity=null;
        try {
            var raw=EntityProxy.INSTANCE.getBukkitEntity(nativeActor);
            if(!(raw instanceof LivingEntity living)||living instanceof Player player && capable.get(player.getUniqueId()) != player || !Bukkit.isOwnedByCurrentRegion(living)||!living.isValid()
                    ||effects.effectLevel(living,EFFECT)<0)return original;
            entity=living;
            Object adjusted = WorldLiquorEffectBridge.INSTANCE.adjustWaterWalk(nativeActor, original, entity);
            if (adjusted == original || closed || !plugin.isEnabled() || effects.effectLevel(entity, EFFECT) < 0) {
                return original;
            }
            return adjusted;
        } catch(VirtualMachineError|ThreadDeath fatal){throw fatal;}
        catch(Throwable error) {
            if(entity==null) {
                boolean report=bindingFailed.compareAndSet(false,true);nativeHook.disableAll();
                if(report)plugin.getLogger().log(java.util.logging.Level.SEVERE,"Water walking bindings failed; original collision movement preserved",error);
            } else {
                UUID id=entity.getUniqueId();nativeHook.active(id,false);
                if(failed.add(id))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Water walking stopped for this entity; original collision movement preserved",error);
            }
            return original;
        }
    }
    @Override public void close(){
        closed=true;
        HandlerList.unregisterAll(this);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
        failed.clear();offered.clear();capable.clear();
        surface.close();
        nativeHook.close();
    }
}
