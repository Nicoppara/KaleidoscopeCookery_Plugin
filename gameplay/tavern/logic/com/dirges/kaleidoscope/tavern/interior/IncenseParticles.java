package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.block.entity.render.DisplayTickSampling;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.api.event.ClientTickEvent;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.*;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.*;

/** Reuses rack display-tick sampling; small plumes are independent of the powered ambient effect. */
public final class IncenseParticles implements Listener,AutoCloseable {
    private record Entry(Object owner,Particle particle,double offset,double range){ }
    private final KaleidoscopeTavernPlugin plugin;
    private final Map<UUID,ConcurrentMap<Long,ConcurrentMap<BlockPos,Entry>>> sources=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public IncenseParticles(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public boolean active(){return !closed&&plugin.isEnabled();}
    public void remove(UUID world,BlockPos pos,Object owner){publish(world,pos,owner,null);}
    public void update(UUID world,BlockPos pos,Object owner,boolean open,Particle particle,double offset,double range){
        publish(world, pos, owner, new Entry(owner, open ? particle : null, offset, range));
    }
    private void publish(UUID world, BlockPos pos, Object owner, Entry entry) {
        if (closed) return;
        boolean show = entry != null;
        sources.compute(world,(id,chunks)->{
            if(chunks==null){if(!show)return null;chunks=new ConcurrentHashMap<>();}
            chunks.compute(DisplayTickSampling.chunk(pos.x()>>4,pos.z()>>4),(key,positions)->{
                if(positions==null){if(!show)return null;positions=new ConcurrentHashMap<>();}
                positions.compute(pos,(spot,previous)->show&&!closed?entry:previous!=null&&previous.owner==owner?null:previous);
                return positions.isEmpty()?null:positions;
            });return chunks.isEmpty()?null:chunks;
        });if(closed)sources.clear();
    }
    @EventHandler(priority=EventPriority.MONITOR) public void tick(ClientTickEvent event){
        var player=event.getPlayer();if(!active()||sources.isEmpty()||!plugin.feature("incense-particles")||!Bukkit.isOwnedByCurrentRegion(player))return;
        var chunks=sources.get(player.getWorld().getUID());if(chunks==null)return;var point=player.getLocation();int x=point.getBlockX(),y=point.getBlockY(),z=point.getBlockZ();var random=ThreadLocalRandom.current();
        DisplayTickSampling.nearby(chunks,x,z,(key,positions)->{
            for(var value:positions.entrySet()){
                var pos=value.getKey();var entry=value.getValue();int sampled=DisplayTickSampling.sample(pos.x()-x,pos.y()-y,pos.z()-z,random);
                for (int index = 0; index < sampled && !closed; index++) {
                    double cx = pos.x() + .5, cy = pos.y() + .5, cz = pos.z() + .5;
                    if (random.nextInt(3) == 0) {
                        player.spawnParticle(Particle.SMOKE, cx, cy, cz, 0,
                                random.nextGaussian() * .01, .02 + random.nextDouble() * .01,
                                random.nextGaussian() * .01, 1);
                    }
                    if (entry.particle == null) continue;
                    for (int i = 0; i < 5; i++) {
                        player.spawnParticle(entry.particle, cx + random.nextDouble(-16, 16),
                                cy + entry.offset + random.nextDouble() * entry.range,
                                cz + random.nextDouble(-16, 16), 1, 0, 0, 0, 0);
                    }
                }
            }
        });
    }
    @Override public void close(){closed=true;sources.clear();HandlerList.unregisterAll(this);}
}
