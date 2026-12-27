package net.kaleidoscope.lib.bukkit.inventory;

import java.lang.invoke.*;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import net.kaleidoscope.lib.api.internal.EntityRollbackService;

/** One host-owned tombstone log and listener, shared by all module output transactions. */
public final class SharedEntityRollback implements EntityRollbackService,AutoCloseable {
    private final EntityRollbackRecovery recovery;
    private final Plugin host;
    public SharedEntityRollback(Plugin host) {
        this.host=host;
        try{recovery=new EntityRollbackRecovery(new EntityRollbackLedger(host.getDataFolder().toPath().resolve("rollback-entities-v1.txt")),host.getLogger(),this);}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot load failed output recovery",error);}
        host.getServer().getPluginManager().registerEvents(recovery,host);
        recovery.recoverLoaded(host);
    }
    public void importLedger(Path file) {
        try{for(UUID id:new EntityRollbackLedger(file).entries())recovery.remember(id);}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot import failed output recovery: "+file,error);}
        recovery.recoverLoaded(host);
    }
    private void remember(UUID id,Logger logger){
        try{recovery.remember(id);}catch(java.io.IOException error){logger.log(Level.SEVERE,"Cannot persist entity rollback UUID "+id+"; only in-memory recovery is available",error);}
    }
    public void close(){HandlerList.unregisterAll(recovery);}
    private record Bindings(MethodHandle scheduler,MethodHandle schedule,MethodHandle raw,MethodHandle bukkit,MethodHandle reason,MethodHandle uuid,Object discarded,Object killed){ }
    private static final class Native {
        static final Bindings API=resolve();
        private static Bindings resolve(){try{
            var lookup=MethodHandles.lookup();Class<?> craft=Class.forName("org.bukkit.craftbukkit.entity.CraftEntity"),scheduler=Class.forName("io.papermc.paper.threadedregions.EntityScheduler"),actor=Class.forName("net.minecraft.world.entity.Entity"),reason=Class.forName("net.minecraft.world.entity.Entity$RemovalReason");
            return new Bindings(lookup.unreflectGetter(craft.getField("taskScheduler")).asType(MethodType.methodType(Object.class,Object.class)),
                lookup.unreflect(scheduler.getMethod("schedule",Consumer.class,Consumer.class,long.class)).asType(MethodType.methodType(boolean.class,Object.class,Consumer.class,Consumer.class,long.class)),
                lookup.unreflect(craft.getMethod("getHandleRaw")).asType(MethodType.methodType(Object.class,Object.class)),
                lookup.unreflect(actor.getMethod("getBukkitEntity")).asType(MethodType.methodType(Object.class,Object.class)),
                lookup.unreflect(actor.getMethod("getRemovalReason")).asType(MethodType.methodType(Object.class,Object.class)),
                lookup.unreflect(actor.getMethod("getUUID")).asType(MethodType.methodType(UUID.class,Object.class)),reason.getField("DISCARDED").get(null),reason.getField("KILLED").get(null));
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Unsupported native entity cleanup API",error);}}
    }

    public boolean discard(Entity entity){
        Logger logger=host.getLogger();
        try{
            if(Bukkit.isOwnedByCurrentRegion(entity)){entity.remove();boolean removed=terminal(Native.API,(Object)Native.API.raw.invokeExact((Object)entity),logger);if(!removed)remember(entity.getUniqueId(),logger);return removed;}
            remember(entity.getUniqueId(),logger);
            return queue(entity);
        }catch(Throwable error){remember(entity.getUniqueId(),logger);logger.log(Level.SEVERE,"Cannot roll back an uncommitted entity",error);return false;}
    }
    boolean queue(Entity entity){
        Logger logger=host.getLogger();
        try{
            var api=Native.API;Object scheduler=api.scheduler.invokeExact((Object)entity),original=api.raw.invokeExact((Object)entity);UUID id=(UUID)api.uuid.invokeExact(original);
            Consumer<Object> run=actor->{try{((Entity)(Object)api.bukkit.invokeExact(actor)).remove();terminal(api,actor,logger);}catch(Throwable error){logger.log(Level.SEVERE,"Deferred entity rollback failed: "+id,error);}};
            Consumer<Object> retired=actor->{try{terminal(api,actor,logger);}catch(Throwable error){logger.log(Level.SEVERE,"Cannot inspect retired rollback entity: "+id,error);}};
            if((boolean)api.schedule.invokeExact(scheduler,(Consumer)run,(Consumer)retired,1L))return true;
            return terminal(api,(Object)api.raw.invokeExact((Object)entity),logger);
        }catch(Throwable error){logger.log(Level.SEVERE,"Cannot enqueue an uncommitted entity rollback",error);return false;}
    }
    private static boolean terminal(Bindings api,Object actor,Logger logger)throws Throwable{
        Object reason=api.reason.invokeExact(actor);if(reason==api.discarded||reason==api.killed)return true;
        UUID id=(UUID)api.uuid.invokeExact(actor);logger.warning("Uncommitted entity rollback retired without destruction: "+id+" ("+(reason==null?"unknown":((Enum<?>)reason).name())+"); recovery remains pending on entity load");return false;
    }
}
