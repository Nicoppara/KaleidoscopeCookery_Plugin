package net.kaleidoscope.lib.bukkit;

import io.netty.channel.*;
import io.netty.util.ReferenceCountUtil;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.internal.PlayerPacketAdapter;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.plugin.Plugin;

/** One packet handler per connection; gameplay callbacks run only on the player thread. */
final class SharedPlayerSessions implements Listener,AutoCloseable {
    private static final String HANDLER="kaleidoscope_player_sessions";
    private final Plugin host;
    private final PlayerPacketAdapter packets;
    private final boolean folia;
    private final Map<UUID,Session> sessions=new ConcurrentHashMap<>();
    private final List<Consumer<Player>> respawn=new CopyOnWriteArrayList<>();
    private volatile boolean closed;
    SharedPlayerSessions(Plugin host,PlayerPacketAdapter packets,boolean folia){this.host=host;this.packets=packets;this.folia=folia;}
    void start() {
        host.getServer().getPluginManager().registerEvents(this,host);
        for(Player player:host.getServer().getOnlinePlayers())player.getScheduler().run(host,task->session(player),null);
    }
    AutoCloseable onRespawn(Consumer<Player> callback) {
        if(closed)throw new IllegalStateException("Player services closed");
        respawn.add(callback);return ()->respawn.remove(callback);
    }
    Channel channel(Player player) {
        if(packets==null)throw new UnsupportedOperationException("No player connection adapter for this version");
        return session(player).channel;
    }
    AutoCloseable blockSpectatorTeleport(Player player) {
        if(packets==null)throw new UnsupportedOperationException("No player packet adapter for this Minecraft version");
        Session session=session(player);
        if(session.channel==null)throw new IllegalStateException("Player connection is unavailable");
        session.locks.incrementAndGet();
        AtomicBoolean released=new AtomicBoolean();
        return ()->{if(released.compareAndSet(false,true))session.locks.decrementAndGet();};
    }
    private Session session(Player player) {
        if(closed)throw new IllegalStateException("Player services closed");
        return sessions.compute(player.getUniqueId(),(id,old)->{
            Channel channel=packets==null?null:packets.channel(player);
            if(old!=null&&old.player==player&&old.channel==channel&&!old.disposed)return old;
            if(old!=null)old.close();
            Session next=new Session(player,channel);next.install();return next;
        });
    }
    @EventHandler public void joined(PlayerJoinEvent event){session(event.getPlayer());}
    @EventHandler public void died(PlayerDeathEvent event){session(event.getEntity()).awaitingRespawn=true;}
    @EventHandler public void respawned(PlayerRespawnEvent event){session(event.getPlayer()).signal(true);}
    @EventHandler public void quit(PlayerQuitEvent event){
        Session session=sessions.get(event.getPlayer().getUniqueId());
        if(session!=null&&session.player==event.getPlayer()&&sessions.remove(event.getPlayer().getUniqueId(),session))session.close();
    }
    @Override public void close(){closed=true;respawn.clear();sessions.values().forEach(Session::close);sessions.clear();HandlerList.unregisterAll(this);}
    private void onChannel(Channel channel,Runnable task) {
        if(channel==null)return;
        try{if(channel.eventLoop().inEventLoop())task.run();else channel.eventLoop().execute(task);}
        catch(RejectedExecutionException ignored){/* Disconnected channel has already disposed its pipeline. */}
    }
    private final class Session implements AutoCloseable {
        final Player player;
        final Channel channel;
        final AtomicInteger locks=new AtomicInteger();
        final AtomicBoolean queued=new AtomicBoolean();
        final AtomicBoolean tickQueued=new AtomicBoolean();
        ChannelInboundHandlerAdapter handler;
        volatile boolean disposed,awaitingRespawn;
        volatile io.papermc.paper.threadedregions.scheduler.ScheduledTask poll;
        volatile io.papermc.paper.threadedregions.scheduler.ScheduledTask tickFallback;
        Session(Player player,Channel channel){this.player=player;this.channel=channel;awaitingRespawn=player.isDead();}
        void install(){
            if(packets!=null&&!packets.supportsClientTicks())tickFallback=player.getScheduler().runAtFixedRate(host,task->tick(),null,1,1);
            onChannel(channel,()->{
            if(disposed||closed)return;
            ChannelPipeline pipeline=channel.pipeline();
            if(pipeline.get("packet_handler")==null)throw new IllegalStateException("Missing player packet handler");
            if(pipeline.get(HANDLER)!=null)pipeline.remove(HANDLER);
            handler=new ChannelInboundHandlerAdapter(){
                @Override public void channelRead(ChannelHandlerContext context,Object message)throws Exception {
                    if(!disposed&&locks.get()>0&&packets.isSpectatorTeleport(message)){ReferenceCountUtil.release(message);return;}
                    boolean request=!disposed&&folia&&packets.isRespawnRequest(message);
                    super.channelRead(context,message);
                    if(!disposed&&packets.isClientTick(message)&&tickQueued.compareAndSet(false,true)){
                        var task=player.getScheduler().run(host,ignored->{tickQueued.set(false);tick();},()->tickQueued.set(false));
                        if(task==null)tickQueued.set(false);
                    }
                    if(request)signal(false);
                }
                @Override public void channelInactive(ChannelHandlerContext context)throws Exception {
                    Session.this.close();sessions.remove(player.getUniqueId(),Session.this);super.channelInactive(context);
                }
            };
            pipeline.addBefore("packet_handler",HANDLER,handler);
        });}
        void tick(){if(!disposed&&!closed&&player.isOnline())new net.kaleidoscope.lib.api.event.ClientTickEvent(player).callEvent();}
        void signal(boolean bukkitEvent) {
            if(disposed||closed||!bukkitEvent&&!awaitingRespawn||!queued.compareAndSet(false,true))return;
            AtomicInteger attempts=new AtomicInteger();
            try {
                poll=player.getScheduler().runAtFixedRate(host,task->{
                    if(disposed||closed||!player.isOnline()){task.cancel();queued.set(false);return;}
                    if(player.isDead()) {
                        if(attempts.incrementAndGet()>=200){task.cancel();queued.set(false);}
                        return;
                    }
                    awaitingRespawn=false;task.cancel();queued.set(false);
                    for(var callback:respawn)try{callback.accept(player);}
                    catch(RuntimeException error){host.getLogger().log(java.util.logging.Level.WARNING,"Module respawn callback failed",error);}
                },()->queued.set(false),1,1);
                if(poll==null)queued.set(false);
                else if(disposed||closed)poll.cancel();
            } catch(RuntimeException error){queued.set(false);if(!closed)host.getLogger().log(java.util.logging.Level.WARNING,"Cannot schedule respawn observation",error);}
        }
        public void close(){
            disposed=true;queued.set(false);
            if(poll!=null)poll.cancel();
            if(tickFallback!=null)tickFallback.cancel();
            onChannel(channel,()->{if(handler!=null&&channel.pipeline().get(HANDLER)==handler)channel.pipeline().remove(handler);});
        }
    }
}
