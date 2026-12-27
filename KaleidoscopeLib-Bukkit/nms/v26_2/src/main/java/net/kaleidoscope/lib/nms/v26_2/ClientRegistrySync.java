package net.kaleidoscope.lib.nms.v26_2;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import io.papermc.paper.connection.PaperCommonConnection;
import io.papermc.paper.event.connection.configuration.PlayerConnectionInitialConfigureEvent;
import io.papermc.paper.event.connection.configuration.PlayerConnectionReconfigureEvent;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.UnconfiguredPipelineHandler;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Gates outbound packets during a native transaction. */
public final class ClientRegistrySync implements Listener {
    private static final String HANDLER = "kaleidoscope-registry-sync";
    private static final java.lang.reflect.Field ENCODER_PROTOCOL = NativeFields.field(PacketEncoder.class, "protocolInfo");
    private static final Set<PacketType<?>> CONFIGURATION_PACKETS = configurationPackets();
    private final JavaPlugin plugin;
    private final Set<Gate> gates = ConcurrentHashMap.newKeySet();
    private final Map<Connection, Gate> requested = new ConcurrentHashMap<>();
    private volatile boolean syncing;

    public ClientRegistrySync(JavaPlugin plugin) { this.plugin = plugin; }

    private static Set<PacketType<?>> configurationPackets() {
        Set<PacketType<?>> packets = new HashSet<>();
        ConfigurationProtocols.CLIENTBOUND_TEMPLATE.details().listPackets((type, id) -> packets.add(type));
        return Set.copyOf(packets);
    }

    public CompletableFuture<Void> pauseClients() {
        syncing = true;
        requested.keySet().removeIf(connection -> !connection.isConnected());
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (var player : Bukkit.getOnlinePlayers()) {
            CompletableFuture<Void> ready = new CompletableFuture<>();
            tasks.add(ready);
            boolean scheduled = player.getScheduler().execute(plugin, () -> {
                try {
                    if (player.isOnline()) {
                        player.closeInventory();
                        var connection = ((CraftPlayer) player).getHandle().connection;
                        Gate gate = gate(connection.connection, false);
                        if (gate == null) throw new IllegalStateException("A previous client configuration is still finishing");
                        if (gate != null) {
                            requested.put(connection.connection, gate);
                            try {
                                connection.switchToConfig();
                            } catch (Throwable ex) {
                                requested.remove(connection.connection, gate);
                                gate.cancelIfNotStarted();
                                throw ex;
                            }
                        }
                    }
                    ready.complete(null);
                } catch (Throwable ex) { ready.completeExceptionally(ex); }
            }, () -> ready.complete(null), 1);
            if (!scheduled) ready.complete(null);
        }
        return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new))
                .orTimeout(15, java.util.concurrent.TimeUnit.SECONDS);
    }

    @EventHandler
    public void initialConfiguration(PlayerConnectionInitialConfigureEvent event) {
        if (!syncing) return;
        var common = (ServerCommonPacketListenerImpl) NativeFields.read(
                NativeFields.field(PaperCommonConnection.class, "packetListener"), event.getConnection());
        gate(common.connection, true);
    }

    @EventHandler
    public void reconfigure(PlayerConnectionReconfigureEvent event) {
        var listener = (ServerConfigurationPacketListenerImpl) NativeFields.read(
                NativeFields.field(PaperCommonConnection.class, "packetListener"), event.getConnection());
        Gate gate = requested.remove(listener.connection);
        if (gate == null) return;
        // Generate the registry packets after commit or rollback, even if the proxy acknowledged early.
        gate.transactionFinished.thenRun(() -> {
            if (!plugin.isEnabled() || !listener.connection.isConnected()) return;
            plugin.getServer().getGlobalRegionScheduler().run(plugin, task -> {
                if (listener.connection.isConnected()) listener.startConfiguration();
            });
        });
    }

    private Gate gate(Connection connection, boolean configurationStarted) {
        var pipeline = connection.channel.pipeline();
        synchronized (gates) {
            if (pipeline.get(HANDLER) != null || !syncing) return null;
            Gate gate = new Gate(connection, configurationStarted);
            gates.add(gate);
            pipeline.addBefore("packet_handler", HANDLER, gate);
            // A broken client/proxy must not remain in configuration forever.
            gate.timeout = plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, task -> {
                if (gates.contains(gate) && connection.isConnected()) {
                    plugin.getLogger().warning("Client registry synchronization timed out; closing affected connection");
                    connection.disconnect(net.minecraft.network.chat.Component.literal("Registry synchronization timed out. Please reconnect."));
                }
            }, 400);
            return gate;
        }
    }

    public void resumeClients() {
        synchronized (gates) {
            syncing = false;
            for (Gate gate : List.copyOf(gates)) gate.release();
        }
    }

    public void close() {
        resumeClients();
        for (Gate gate : List.copyOf(gates)) {
            if (gate.connection.isConnected()) gate.connection.disconnect(net.minecraft.network.chat.Component.literal("KaleidoscopeLib is shutting down."));
        }
        requested.clear();
    }

    private final class Gate extends ChannelDuplexHandler {
        private record Pending(Packet<?> packet, ChannelPromise promise) { }
        private final Connection connection;
        private final CompletableFuture<Void> transactionFinished = new CompletableFuture<>();
        private final List<Pending> queued = new ArrayList<>();
        private volatile ChannelHandlerContext context;
        private boolean configuring;
        private boolean finishing;
        private boolean released;
        private io.papermc.paper.threadedregions.scheduler.ScheduledTask timeout;

        Gate(Connection connection, boolean configuring) {
            this.connection = connection;
            this.configuring = configuring;
        }

        @Override public void handlerAdded(ChannelHandlerContext context) {
            this.context = context;
            if (transactionFinished.isDone()) releaseOnEventLoop(context);
        }

        @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
            if (!configuring) {
                if (message instanceof ClientboundStartConfigurationPacket) configuring = true;
                context.write(message, promise);
                return;
            }
            if (message instanceof UnconfiguredPipelineHandler.OutboundConfigurationTask) {
                // Vanilla waits for these writes to complete before sending the next protocol's packets.
                context.write(message, promise);
                if (finishing && outboundProtocol(context) == ConnectionProtocol.PLAY) remove(context);
                else flushConfiguration(context);
                return;
            }
            if (!(message instanceof Packet<?> packet)) {
                context.write(message, promise);
                return;
            }
            // Old player packets can still arrive from a region tick after the switch packet.
            if (finishing || !CONFIGURATION_PACKETS.contains(packet.type())) {
                ReferenceCountUtil.release(packet);
                promise.trySuccess();
            } else if (!released || outboundProtocol(context) != ConnectionProtocol.CONFIGURATION) {
                if (queued.size() >= 16384) {
                    ReferenceCountUtil.release(packet);
                    promise.tryFailure(new IllegalStateException("Registry synchronization queue overflow"));
                    connection.disconnect(net.minecraft.network.chat.Component.literal("Registry synchronization failed. Please reconnect."));
                    return;
                }
                queued.add(new Pending(packet, promise));
            } else {
                writeConfiguration(context, packet, promise);
            }
        }

        void release() {
            transactionFinished.complete(null);
            ChannelHandlerContext current = context;
            if (current != null) current.executor().execute(() -> releaseOnEventLoop(current));
        }

        void cancelIfNotStarted() {
            connection.channel.eventLoop().execute(() -> {
                if (!configuring && context != null) remove(context);
            });
        }

        private void releaseOnEventLoop(ChannelHandlerContext context) {
            released = true;
            flushConfiguration(context);
        }

        private void flushConfiguration(ChannelHandlerContext context) {
            if (!released || queued.isEmpty() || outboundProtocol(context) != ConnectionProtocol.CONFIGURATION) return;
            for (Pending pending : queued) {
                if (finishing) {
                    ReferenceCountUtil.release(pending.packet());
                    pending.promise().trySuccess();
                } else {
                    writeConfiguration(context, pending.packet(), pending.promise());
                }
            }
            queued.clear();
            context.flush();
        }

        private void writeConfiguration(ChannelHandlerContext context, Packet<?> packet, ChannelPromise promise) {
            if (packet instanceof ClientboundFinishConfigurationPacket) finishing = true;
            context.write(packet, promise);
        }

        private ConnectionProtocol outboundProtocol(ChannelHandlerContext context) {
            if (context.pipeline().get("encoder") instanceof PacketEncoder<?> encoder) {
                return ((ProtocolInfo<?>) NativeFields.read(ENCODER_PROTOCOL, encoder)).id();
            }
            return null;
        }

        private void remove(ChannelHandlerContext context) {
            if (timeout != null) timeout.cancel();
            if (context.pipeline().context(this) != null) context.pipeline().remove(this);
            gates.remove(this);
        }

        @Override public void channelInactive(ChannelHandlerContext context) throws Exception {
            if (timeout != null) timeout.cancel();
            requested.remove(connection, this);
            for (Pending pending : queued) {
                ReferenceCountUtil.release(pending.packet());
                pending.promise().tryFailure(new java.nio.channels.ClosedChannelException());
            }
            queued.clear();
            gates.remove(this);
            super.channelInactive(context);
        }
    }
}
