package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityRemoveEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Track only spawned seats, so disable can remove them on their owning region. */
public final class StoolSeats implements Listener,AutoCloseable {
    private final KaleidoscopeTavernPlugin plugin;
    private record Tracked(Entity entity,Runnable retired) { }
    private final Map<UUID,Tracked> active=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public StoolSeats(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public boolean active(){return !closed&&plugin.isEnabled();}
    public KaleidoscopeTavernPlugin plugin(){return plugin;}
    public long version(){return plugin.contentGeneration();}
    public boolean track(Entity entity,Runnable retired) {
        if(!active()||!plugin.feature("furniture-seating"))return false;
        var tracked=new Tracked(entity,retired);active.put(entity.getUniqueId(),tracked);
        if(!active()){active.remove(entity.getUniqueId(),tracked);retired.run();return false;}
        return true;
    }
    public void destroy(BukkitSeat<?> seat) {
        var entity=seat.getSeatEntity();if(entity==null)return;
        destroy(entity);
    }
    public void destroy(Entity entity) {
        var tracked=active.remove(entity.getUniqueId());if(tracked!=null)tracked.retired.run();remove(entity);
    }
    private static void remove(Entity entity) {
        if(Bukkit.isOwnedByCurrentRegion(entity)){if(entity.isValid()||!entity.getPassengers().isEmpty())removeOwned(entity);return;}
        // CE remains enabled while its dependent addon is being disabled.
        var owner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
        if(owner!=null&&owner.isEnabled())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(owner,task->{if(entity.isValid())removeOwned(entity);},null);
    }
    private static void removeOwned(Entity entity) {
        com.dirges.kaleidoscope.tavern.interior.WetSofaSeat.beforeRemove(entity);
        entity.remove();
    }
    @EventHandler(priority=EventPriority.MONITOR) public void removed(EntityRemoveEvent event){var tracked=active.remove(event.getEntity().getUniqueId());if(tracked!=null)tracked.retired.run();}
    @Override public void close(){closed=true;for(var tracked:List.copyOf(active.values())){tracked.retired.run();remove(tracked.entity);}active.clear();}
}
