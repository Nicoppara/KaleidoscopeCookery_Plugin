package net.kaleidoscope.lib.bukkit;

import io.netty.channel.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.client.ClientViewService;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerQuitEvent;

/** Serializes connection mutations and prevents old views from removing newer handlers. */
final class ModuleClientViews implements ClientViewService,AutoCloseable,Listener {
    private record Key(UUID player,String name) { }
    private final ModuleContext context;
    private final SharedPlayerSessions sessions;
    private final Map<Key,View> views=new ConcurrentHashMap<>();
    private final AtomicLong sequence=new AtomicLong();
    private volatile boolean closed;
    ModuleClientViews(ModuleContext context,SharedPlayerSessions sessions){this.context=context;this.sessions=sessions;context.registerListener(this);}
    public synchronized Connection open(Player player,String name,Consumer<Connection> restore) {
        if(closed||!context.active())throw new IllegalStateException("Client views unavailable");
        if(name==null||!name.matches("[a-z0-9_.-]+"))throw new IllegalArgumentException("Invalid view name");
        Channel channel=sessions.channel(player);
        if(channel==null||!channel.isActive())throw new IllegalStateException("Player is disconnected");
        Key key=new Key(player.getUniqueId(),name);
        View next=new View(key,player,channel,Objects.requireNonNull(restore));
        View old=views.put(key,next);if(old!=null)old.close();
        next.enqueue(()->{
            if(next.closing)return;
            try{channel.pipeline().addLast(next.guardName,next.guard);next.ready.complete(null);}
            catch(RuntimeException error){next.ready.completeExceptionally(error);next.close();}
        });
        return next;
    }
    @EventHandler public void quit(PlayerQuitEvent event){for(var view:List.copyOf(views.values()))if(view.player==event.getPlayer())view.close();}
    public synchronized void close(){closed=true;for(var view:List.copyOf(views.values()))view.close();views.clear();HandlerList.unregisterAll(this);}
    private final class View implements Connection {
        final Key key;final Player player;final Channel channel;final Consumer<Connection> restore;
        final String guardName="kaleidoscope-view-"+context.id()+"-"+sequence.incrementAndGet();
        final Map<ChannelHandler,String> handlers=new IdentityHashMap<>();
        final CompletableFuture<Void> ready=new CompletableFuture<>();
        final Set<CompletableFuture<Void>> operations=ConcurrentHashMap.newKeySet();
        volatile boolean closing;
        boolean restoring;
        final ChannelInboundHandlerAdapter guard=new ChannelInboundHandlerAdapter(){
            @Override public void channelInactive(ChannelHandlerContext ctx)throws Exception{View.this.close();super.channelInactive(ctx);}
        };
        View(Key key,Player player,Channel channel,Consumer<Connection> restore){this.key=key;this.player=player;this.channel=channel;this.restore=restore;}
        public CompletionStage<Void> ready(){return ready;}
        public boolean active(){return !closing&&!closed&&context.active()&&channel.isActive();}
        public boolean connected(){return channel.isActive();}
        boolean enqueue(Runnable action){
            try{if(channel.eventLoop().inEventLoop())action.run();else channel.eventLoop().execute(action);return true;}
            catch(RejectedExecutionException error){closing=true;views.remove(key,this);ready.completeExceptionally(error);operations.forEach(future->future.completeExceptionally(error));return false;}
        }
        public CompletionStage<Void> intercept(String anchor,Position position,ChannelHandler handler){
            Objects.requireNonNull(handler);Objects.requireNonNull(position);Objects.requireNonNull(anchor);
            CompletableFuture<Void> result=new CompletableFuture<>();operations.add(result);result.whenComplete((value,error)->operations.remove(result));
            if(!active()){result.completeExceptionally(new IllegalStateException("Client view closed"));return result;}
            enqueue(()->{
                try{
                    if(!active())throw new IllegalStateException("Client view closed");
                    if(!handlers.containsKey(handler)) {
                        String name=guardName+"-"+handlers.size();
                        if(position==Position.BEFORE)channel.pipeline().addBefore(anchor,name,handler);
                        else channel.pipeline().addAfter(anchor,name,handler);
                        handlers.put(handler,name);
                    }
                    result.complete(null);
                }catch(RuntimeException error){result.completeExceptionally(error);close();}
            });return result;
        }
        public boolean execute(Runnable action){return active()&&enqueue(()->{if(active())action.run();});}
        public void send(Object packet){
            Objects.requireNonNull(packet);
            if(!channel.eventLoop().inEventLoop())throw new IllegalStateException("Send client view packets from execute/restore callback");
            if(channel.isActive()&&(active()||restoring)){
                if(packet instanceof net.kaleidoscope.lib.api.client.ClientPayload payload)net.kaleidoscope.lib.api.client.ClientPayloads.send(context.owner(),player,payload);
                else channel.writeAndFlush(packet);
            }
        }
        public synchronized void close(){
            if(closing)return;closing=true;views.remove(key,this);
            ready.completeExceptionally(new IllegalStateException("Client view closed"));
            operations.forEach(future->future.completeExceptionally(new IllegalStateException("Client view closed")));
            enqueue(()->{
                var pipeline=channel.pipeline();
                for(var entry:List.copyOf(handlers.entrySet()))if(pipeline.get(entry.getValue())==entry.getKey())pipeline.remove(entry.getKey());
                handlers.clear();
                if(pipeline.get(guardName)==guard)pipeline.remove(guard);
                if(channel.isActive())try{restoring=true;restore.accept(this);}catch(RuntimeException|LinkageError error){context.logger().log(java.util.logging.Level.WARNING,"Client view restore failed",error);}finally{restoring=false;}
            });
        }
    }
}
