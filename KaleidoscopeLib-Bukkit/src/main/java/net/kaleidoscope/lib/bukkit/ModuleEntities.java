package net.kaleidoscope.lib.bukkit;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.entity.EntityService;
import org.bukkit.Location;
import org.bukkit.entity.*;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

final class ModuleEntities implements EntityService,AutoCloseable {
    private final ModuleContext context;
    private final SharedPlayerSessions sessions;
    private final Set<CompletableFuture<Boolean>> pending=ConcurrentHashMap.newKeySet();
    private final Set<AutoCloseable> owned=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    ModuleEntities(ModuleContext context,SharedPlayerSessions sessions){this.context=context;this.sessions=sessions;}
    public AutoCloseable onRespawn(Consumer<Player> callback){
        Objects.requireNonNull(callback);check();
        return track(sessions.onRespawn(player->{if(!closed&&context.active())callback.accept(player);}));
    }
    public AutoCloseable blockSpectatorTeleport(Player player){
        check();if(!context.active())throw new IllegalStateException("Module is not active");
        return track(sessions.blockSpectatorTeleport(Objects.requireNonNull(player)));
    }
    public CompletionStage<Boolean> teleport(Entity entity,Location destination,TeleportCause cause){return move(entity,destination,cause,()->{},false);}
    public CompletionStage<Boolean> teleportThen(Entity entity,Location destination,Runnable arrived){return move(entity,destination,TeleportCause.PLUGIN,Objects.requireNonNull(arrived),false);}
    public CompletionStage<Boolean> teleportThenPreservingVelocity(Entity entity,Location destination,Runnable arrived){return move(entity,destination,TeleportCause.PLUGIN,Objects.requireNonNull(arrived),true);}
    private CompletionStage<Boolean> move(Entity entity,Location destination,TeleportCause cause,Runnable arrived,boolean retainVelocity){
        Objects.requireNonNull(entity);Objects.requireNonNull(cause);
        Location target=Objects.requireNonNull(destination).clone();Objects.requireNonNull(target.getWorld());target.checkFinite();
        CompletableFuture<Boolean> result=new CompletableFuture<>();
        pending.add(result);result.whenComplete((value,error)->pending.remove(result));
        if(closed||!context.active()){result.complete(false);return result;}
        try{context.scheduler().entity(entity,()->{
            if(result.isDone())return;
            if(closed||!context.active()){result.complete(false);return;}
            try {final org.bukkit.util.Vector motion=retainVelocity?entity.getVelocity().clone():null;
                var teleport=retainVelocity?entity.teleportAsync(target,cause,io.papermc.paper.entity.TeleportFlag.EntityState.RETAIN_PASSENGERS):entity.teleportAsync(target,cause);teleport.whenComplete((success,error)->{
                if(result.isDone())return;
                if(error!=null){result.completeExceptionally(error);return;}
                if(!Boolean.TRUE.equals(success)||closed||!context.active()){result.complete(false);return;}
                try{context.scheduler().entity(entity,()->{
                    if(result.isDone())return;
                    if(closed||!context.active()){result.complete(false);return;}
                    try{if(motion!=null)entity.setVelocity(motion);arrived.run();result.complete(true);}catch(Throwable failure){result.completeExceptionally(failure);}
                },()->result.complete(false));}catch(RuntimeException failure){result.completeExceptionally(failure);}
            });}catch(RuntimeException failure){result.completeExceptionally(failure);}
        },()->result.complete(false));}catch(RuntimeException failure){result.completeExceptionally(failure);}
        return result;
    }
    private void check(){if(closed)throw new IllegalStateException("Module entity service closed");}
    private synchronized AutoCloseable track(AutoCloseable resource) {
        if(closed){try{resource.close();}catch(Exception ignored){}throw new IllegalStateException("Module entity service closed");}
        AutoCloseable lease=new AutoCloseable(){
            private final java.util.concurrent.atomic.AtomicBoolean released=new java.util.concurrent.atomic.AtomicBoolean();
            public void close()throws Exception{if(released.compareAndSet(false,true)){owned.remove(this);resource.close();}}
        };
        owned.add(lease);return lease;
    }
    @Override public synchronized void close(){
        closed=true;pending.forEach(future->future.complete(false));pending.clear();
        for(var resource:List.copyOf(owned))try{resource.close();}catch(Exception failure){context.logger().log(java.util.logging.Level.WARNING,"Cannot release entity session",failure);}
    }
}
