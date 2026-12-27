package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.DisplayTickSampling;
import net.kaleidoscope.lib.api.event.ClientTickEvent;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.*;

/** Rack owners publish occupancy only; each player samples nearby snapshots on their own region. */
public final class CircularRackParticles implements Listener,AutoCloseable {
    private final KaleidoscopeTavernPlugin plugin;
    private final ConcurrentMap<UUID,ConcurrentMap<Long,ConcurrentMap<BlockPos,Object>>> active=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public CircularRackParticles(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public void update(UUID world,BlockPos pos,Object owner,boolean occupied) {
        if(closed)return;
        active.compute(world,(id,chunks)->{
            if(chunks==null){if(!occupied)return null;chunks=new ConcurrentHashMap<>();}
            chunks.compute(DisplayTickSampling.chunk(pos.x()>>4,pos.z()>>4),(key,positions)->{
                if(positions==null){if(!occupied)return null;positions=new ConcurrentHashMap<>();}
                if(occupied&&!closed)positions.put(pos,owner);else positions.remove(pos,owner);
                return positions.isEmpty()?null:positions;
            });
            return chunks.isEmpty()?null:chunks;
        });
        if(closed)active.clear();
    }
    @EventHandler(priority=EventPriority.MONITOR) public void tick(ClientTickEvent event) {
        var player=event.getPlayer();if(closed||active.isEmpty()||!plugin.isEnabled()||!plugin.feature("rack-particles")||!Bukkit.isOwnedByCurrentRegion(player))return;
        var chunks=active.get(player.getWorld().getUID());if(chunks==null)return;
        var point=player.getLocation();int x=point.getBlockX(),y=point.getBlockY(),z=point.getBlockZ();var random=ThreadLocalRandom.current();
        DisplayTickSampling.nearby(chunks,x,z,(key,positions)->{
            for(var pos:positions.keySet()) {
                int count=DisplayTickSampling.sample(pos.x()-x,pos.y()-y,pos.z()-z,.125,random);
                for(int i=0;i<count&&!closed;i++) {
                    double px=pos.x()+(random.nextBoolean()?.125+random.nextDouble()*.25:.875-random.nextDouble()*.25);
                    double py=pos.y()+random.nextDouble();
                    double pz=pos.z()+(random.nextBoolean()?.125+random.nextDouble()*.25:.875-random.nextDouble()*.25);
                    player.spawnParticle(Particle.END_ROD,px,py,pz,0,.01,.01,.01,1);
                }
            }
        });
    }
    @Override public void close(){closed=true;active.clear();}
}
