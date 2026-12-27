package net.kaleidoscope.lib.gameplayadapter;

import io.netty.channel.*;
import java.util.*;
import java.util.concurrent.*;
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
import org.bukkit.craftbukkit.v1_21_R4.entity.CraftPlayer;
import org.bukkit.event.*;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.Plugin;

/** Build configuration only after commit, including logins that passed pre-login already. */
final class LegacyRegistrySync implements Listener,AutoCloseable {
    private static final java.lang.reflect.Field CONNECTION=NativeRegistries.field(ServerCommonPacketListenerImpl.class,"connection");
    private static final java.lang.reflect.Field ENCODER=NativeRegistries.field(PacketEncoder.class,"protocolInfo");
    private static final Set<PacketType<?>> CONFIGURATION_PACKETS=configurationPackets();
    private final Plugin plugin;
    private final Map<Connection,Gate> gates=new ConcurrentHashMap<>();
    private final Map<Connection,Long> generations=Collections.synchronizedMap(new WeakHashMap<>());
    private volatile CompletableFuture<Void> pending=CompletableFuture.completedFuture(null);
    private long generation;
    private volatile boolean closed;
    private LegacyRegistryHooks hooks;
    LegacyRegistrySync(Plugin plugin){this.plugin=plugin;plugin.getServer().getPluginManager().registerEvents(this,plugin);}
    private static Set<PacketType<?>> configurationPackets(){var packets=new HashSet<PacketType<?>>();ConfigurationProtocols.CLIENTBOUND_TEMPLATE.details().listPackets((type,id)->packets.add(type));return Set.copyOf(packets);}
    synchronized CompletionStage<Void> pause(){
        if(closed||!pending.isDone()||!gates.isEmpty())return CompletableFuture.failedFuture(new IllegalStateException("A client registry configuration is still active"));
        if(hooks==null)hooks=new LegacyRegistryHooks(this::configuration);
        pending=new CompletableFuture<>();generation++;var tasks=new ArrayList<CompletableFuture<Void>>();
        // Older Paper has no initial-configuration event. A configuration already in progress
        // may contain an old registry snapshot; it must reconnect instead of entering stale play.
        var server=((org.bukkit.craftbukkit.v1_21_R4.CraftServer)Bukkit.getServer()).getServer();
        var connections=server.getConnection().getConnections();
        synchronized(connections){for(var connection:List.copyOf(connections)){
            if(connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl&&!gates.containsKey(connection))disconnect(connection,"Registries are updating. Please reconnect.");
        }}
        for(var player:Bukkit.getOnlinePlayers()){
            var ready=new CompletableFuture<Void>();tasks.add(ready);
            if(!player.getScheduler().execute(plugin,()->{
                if(!player.isOnline()){ready.complete(null);return;}
                player.closeInventory();var listener=((CraftPlayer)player).getHandle().connection;
                var connection=connection(listener);var gate=gate(connection,ready,false);
                connection.channel.eventLoop().execute(()->{
                    try{
                        if(!player.getScheduler().execute(plugin,()->{
                            try{if(player.isOnline()&&((CraftPlayer)player).getHandle().connection==listener)listener.switchToConfig();else gate.cancel();}
                            catch(Throwable failure){ready.completeExceptionally(failure);gate.cancel();}
                        },gate::cancel,1))gate.cancel();
                    }
                    catch(Throwable failure){ready.completeExceptionally(failure);gate.cancel();}
                });
            },()->ready.complete(null),1))ready.complete(null);
        }
        return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).orTimeout(15,TimeUnit.SECONDS);
    }
    private Connection connection(Object listener){return (Connection)NativeRegistries.read(CONNECTION,listener);}
    private synchronized boolean configuration(String phase,Object listener){
        if(closed)return false;
        var connection=connection(listener);var gate=gates.get(connection);
        if(phase.equals("acknowledged")){
            if(gate!=null&&connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl configuration){
                gate.listener=configuration;gate.ready.complete(null);if(pending.isDone())gate.start();
            }
            return false;
        }
        if(phase.equals("finish")){
            if(!pending.isDone()||generations.getOrDefault(connection,-1L)!=generation){disconnect(connection,"Registries are updating. Please reconnect.");return true;}
            return false;
        }
        if(!pending.isDone()){
            if(gate==null)gate=gate(connection,new CompletableFuture<>(),true);
            gate.listener=(ServerConfigurationPacketListenerImpl)listener;
            return true;
        }
        // Some Paper versions/plugins also start a reconfiguration. Accept it once only.
        if(gate!=null){if(gate.started)return true;gate.started=true;}
        generations.put(connection,generation);
        return false;
    }
    @EventHandler(priority=EventPriority.LOWEST) public synchronized void joined(org.bukkit.event.player.PlayerJoinEvent event){
        // Covers the gap between native finish handling and insertion into Bukkit's player list.
        if(generation==0)return;
        var connection=connection(((CraftPlayer)event.getPlayer()).getHandle().connection);
        if(!pending.isDone()||generations.getOrDefault(connection,-1L)!=generation)disconnect(connection,"Registries changed while joining. Please reconnect.");
    }
    private Gate gate(Connection connection,CompletableFuture<Void> ready,boolean configuring){
        var gate=new Gate(connection,ready,configuring);
        if(gates.putIfAbsent(connection,gate)!=null)throw new IllegalStateException("Duplicate native configuration gate");
        try{
            connection.channel.pipeline().addBefore("packet_handler",gate.name,gate);
            gate.timeout=plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin,task->{
                if(gates.get(connection)==gate){disconnect(connection,"Registry synchronization timed out. Please reconnect.");gate.cancel();}
            },400);
        }catch(Throwable failure){gate.cancel();throw failure;}
        return gate;
    }
    private void disconnect(Connection connection,String message){connection.disconnect(net.minecraft.network.chat.Component.literal(message));}
    @EventHandler(priority=EventPriority.LOWEST) public void login(AsyncPlayerPreLoginEvent event){
        try{pending.get(15,TimeUnit.SECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,"Registry update in progress; reconnect.");}
        catch(ExecutionException|TimeoutException failure){event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,"Registry update in progress; reconnect.");}
    }
    synchronized void resume(){pending.complete(null);for(var gate:List.copyOf(gates.values()))gate.release();}
    public synchronized void close(){
        closed=true;pending.complete(null);
        for(var gate:List.copyOf(gates.values())){disconnect(gate.connection,"KaleidoscopeLib is shutting down.");gate.cancel();}
        if(hooks!=null){hooks.close();hooks=null;}HandlerList.unregisterAll(this);
    }
    private final class Gate extends ChannelDuplexHandler {
        private record Queued(Packet<?> packet,ChannelPromise promise){}
        final Connection connection;final CompletableFuture<Void> ready;final String name="kaleidoscope-native-sync-"+UUID.randomUUID();
        final List<Queued> queued=new ArrayList<>();
        volatile ChannelHandlerContext context;volatile ServerConfigurationPacketListenerImpl listener;
        boolean configuring,finishing,released;volatile boolean started,startScheduled;
        io.papermc.paper.threadedregions.scheduler.ScheduledTask timeout;
        Gate(Connection connection,CompletableFuture<Void> ready,boolean configuring){this.connection=connection;this.ready=ready;this.configuring=configuring;}
        @Override public void handlerAdded(ChannelHandlerContext context){this.context=context;}
        void start(){
            if(listener==null||started||startScheduled)return;startScheduled=true;
            plugin.getServer().getGlobalRegionScheduler().execute(plugin,()->{
                synchronized(LegacyRegistrySync.this){
                    startScheduled=false;
                    if(closed||!pending.isDone()||started||!connection.isConnected()||gates.get(connection)!=this)return;
                    if(connection.getPacketListener()!=listener){cancel();return;}
                    try{listener.startConfiguration();}catch(Throwable error){LegacyRegistrySync.this.disconnect(connection,"Registry synchronization failed. Please reconnect.");cancel();plugin.getLogger().log(java.util.logging.Level.SEVERE,"Cannot start client registry configuration",error);}
                }
            });
        }
        @Override public void write(ChannelHandlerContext context,Object message,ChannelPromise promise){
            if(!configuring){if(message instanceof ClientboundStartConfigurationPacket)configuring=true;context.write(message,promise);return;}
            if(message instanceof UnconfiguredPipelineHandler.OutboundConfigurationTask){context.write(message,promise);if(finishing&&protocol()==ConnectionProtocol.PLAY)remove();else flush();return;}
            if(!(message instanceof Packet<?> packet)){context.write(message,promise);return;}
            if(finishing||!CONFIGURATION_PACKETS.contains(packet.type())){io.netty.util.ReferenceCountUtil.release(packet);promise.trySuccess();}
            else if(!released||protocol()!=ConnectionProtocol.CONFIGURATION){
                if(queued.size()>=16384){io.netty.util.ReferenceCountUtil.release(packet);promise.tryFailure(new IllegalStateException("Configuration queue overflow"));LegacyRegistrySync.this.disconnect(connection,"Registry synchronization failed. Please reconnect.");cancel();}
                else queued.add(new Queued(packet,promise));
            }else writeConfiguration(packet,promise);
        }
        ConnectionProtocol protocol(){var encoder=context.pipeline().get("encoder");return encoder instanceof PacketEncoder<?>?((ProtocolInfo<?>)NativeRegistries.read(ENCODER,encoder)).id():null;}
        void writeConfiguration(Packet<?> packet,ChannelPromise promise){if(packet instanceof ClientboundFinishConfigurationPacket)finishing=true;context.write(packet,promise);}
        void flush(){if(!released||protocol()!=ConnectionProtocol.CONFIGURATION)return;for(var entry:queued)writeConfiguration(entry.packet(),entry.promise());queued.clear();context.flush();}
        void release(){connection.channel.eventLoop().execute(()->{released=true;if(context!=null)flush();});start();}
        void remove(){if(timeout!=null)timeout.cancel();gates.remove(connection,this);if(context!=null&&context.pipeline().context(this)!=null)context.pipeline().remove(this);}
        void cancel(){ready.complete(null);connection.channel.eventLoop().execute(()->{for(var entry:queued){io.netty.util.ReferenceCountUtil.release(entry.packet());entry.promise().tryFailure(new java.nio.channels.ClosedChannelException());}queued.clear();remove();});}
        @Override public void channelInactive(ChannelHandlerContext context)throws Exception{cancel();super.channelInactive(context);}
    }
}
