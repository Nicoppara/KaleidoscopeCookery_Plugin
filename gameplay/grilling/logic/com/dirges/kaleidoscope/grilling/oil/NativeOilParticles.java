package com.dirges.kaleidoscope.grilling.oil;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.DisplayTickSampling;
import net.kaleidoscope.lib.api.event.ClientTickEvent;
import net.momirealms.craftengine.core.world.*;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.random.RandomGenerator;

/** Oil owners publish positions; only the viewer's region samples and sends display particles. */
public final class NativeOilParticles implements Listener,AutoCloseable {
    private final KaleidoscopeGrillingPlugin plugin;
    private final ConcurrentMap<UUID,ConcurrentMap<SectionPos,ConcurrentMap<BlockPos,Object>>> active=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public NativeOilParticles(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    public void update(UUID world,BlockPos pos,Object owner,boolean visible){
        if(closed)return;
        active.compute(world,(id,sections)->{
            if(sections==null){if(!visible)return null;sections=new ConcurrentHashMap<>();}
            sections.compute(SectionPos.of(pos),(key,positions)->{
                if(positions==null){if(!visible)return null;positions=new ConcurrentHashMap<>();}
                if(visible&&!closed)positions.put(pos,owner);else positions.remove(pos,owner);
                return positions.isEmpty()?null:positions;
            });
            return sections.isEmpty()?null:sections;
        });
        if(closed)active.clear();
    }
    record Burst(double x,double y,double z,boolean flame){ }
    private static Burst burst(BlockPos pos,RandomGenerator random){return new Burst(pos.x()+.15+random.nextDouble()*.7,pos.y()+.75+random.nextDouble()*.2,pos.z()+.15+random.nextDouble()*.7,random.nextBoolean());}
    void visit(UUID world,int x,int y,int z,LongPredicate sent,RandomGenerator random,Consumer<Burst> emit){
        if(closed)return;var sections=active.get(world);if(sections==null)return;
        int minX=(x-31)>>4,maxX=(x+31)>>4,minZ=(z-31)>>4,maxZ=(z+31)>>4;
        int minY=(y-31)>>4,maxY=(y+31)>>4;
        var nearby=new ArrayList<ConcurrentMap<BlockPos,Object>>();int count=0;
        // Sparse worlds generally have only one or two pools, often far from this viewer.
        if(sections.size()<=16){
            for(var key:sections.keySet()){
                if(key.x()<minX||key.x()>maxX||key.y()<minY||key.y()>maxY||key.z()<minZ||key.z()>maxZ)continue;
                var positions=sections.get(key);
                if(positions==null||!sent.test(ChunkPos.asLong(key.x(),key.z())))continue;
                nearby.add(positions);count+=positions.size();
            }
        }else{
            for(int cx=minX;cx<=maxX;cx++)for(int cz=minZ;cz<=maxZ;cz++){
                boolean visible=false;
                for(int cy=minY;cy<=maxY;cy++){
                    var positions=sections.get(new SectionPos(cx,cy,cz));
                    if(positions==null)continue;
                    if(!visible&&!sent.test(ChunkPos.asLong(cx,cz)))break;
                    visible=true;
                    nearby.add(positions);count+=positions.size();
                }
            }
        }
        if(count==0)return;
        if(count<=1334){
            for(var positions:nearby)for(var pos:positions.keySet()){
                int visits=DisplayTickSampling.sample(pos.x()-x,pos.y()-y,pos.z()-z,.2,random);
                for(int i=0;i<visits&&!closed;i++)emit.accept(burst(pos,random));
                if(closed)return;
            }
        }else{
            // Dense pools use vanilla's bounded 667 trials per radius rather than scanning every oil cell.
            for(int range=16;range<=32;range*=2)for(int i=0;i<667&&!closed;i++){
                if(random.nextInt(5)!=0)continue;
                var pos=new BlockPos(x+random.nextInt(range)-random.nextInt(range),y+random.nextInt(range)-random.nextInt(range),z+random.nextInt(range)-random.nextInt(range));
                if(!sent.test(ChunkPos.asLong(pos.x()>>4,pos.z()>>4)))continue;
                var positions=sections.get(SectionPos.of(pos));if(positions!=null&&positions.containsKey(pos))emit.accept(burst(pos,random));
            }
        }
    }
    @EventHandler(priority=EventPriority.MONITOR) public void tick(ClientTickEvent event){
        var player=event.getPlayer();if(closed||active.isEmpty()||!plugin.isEnabled()||!plugin.worldOilsReady()||!Bukkit.isOwnedByCurrentRegion(player))return;
        var point=player.getLocation();visit(player.getWorld().getUID(),point.getBlockX(),point.getBlockY(),point.getBlockZ(),player::isChunkSent,ThreadLocalRandom.current(),burst->{
            player.spawnParticle(Particle.LAVA,burst.x,burst.y,burst.z,0,0,.05,0,1);
            if(burst.flame)player.spawnParticle(Particle.FLAME,burst.x,burst.y,burst.z,0,0,.035,0,1);
        });
    }
    @Override public void close(){closed=true;active.clear();}
}
