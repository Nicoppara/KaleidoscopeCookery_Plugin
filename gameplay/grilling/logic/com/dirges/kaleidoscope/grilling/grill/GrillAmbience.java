package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.DisplayTickSampling;
import net.kaleidoscope.lib.api.event.ClientTickEvent;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerQuitEvent;
import java.util.*;
import java.util.concurrent.*;

/** Block owners publish snapshots; each player emits particles and sound packets on their own region. */
public final class GrillAmbience implements Listener,AutoCloseable {
    // Source Ogg: 1,363,968 samples at 48 kHz; checked against the bundled asset.
    public static final long LOOP_NANOS=28_416_000_000L;
    private final KaleidoscopeGrillingPlugin plugin;
    private final GrillAudio sounds=new GrillAudio();
    private final ConcurrentMap<UUID,ConcurrentMap<Long,ConcurrentMap<BlockPos,Source>>> active=new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID,Session> sessions=new ConcurrentHashMap<>();
    private volatile boolean closed;
    private static final class Source {
        final Object owner;final int id=EntityUtils.ENTITY_COUNTER.incrementAndGet();final Object spawn,remove;
        volatile boolean occupied;
        Source(Object owner,BlockPos pos,boolean occupied){
            this.owner=owner;this.occupied=occupied;
            spawn=ClientboundAddEntityPacketProxy.INSTANCE.newInstance(id,UUID.randomUUID(),pos.x()+.5,pos.y()+.35,pos.z()+.5,0,0,EntityTypesProxy.ITEM_DISPLAY,0,Vec3Proxy.ZERO,0);
            var ids=new IntArrayList();ids.add(id);remove=ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids);
        }
    }
    private static final class Playback {long seen,next;Playback(long seen,long next){this.seen=seen;this.next=next;}}
    private final class Session {
        final Player player;final net.momirealms.craftengine.core.entity.player.Player client;
        final Map<Source,Playback> playing=new HashMap<>();long frame;
        Session(Player player){this.player=player;client=BukkitAdaptor.adapt(player);}
        void play(Source source,long now){
            var clip=playing.get(source);
            if(clip==null){CraftEnginePackets.sendAll(client, List.of(source.spawn,sounds.play(client,source.id)));playing.put(source,new Playback(frame,now+LOOP_NANOS));}
            // shortcut: vanilla sound packets have no looping flag; clip joins depend on client ticks and network timing.
            else {clip.seen=frame;if(now-clip.next>=0){CraftEnginePackets.send(client, sounds.play(client,source.id));clip.next=now+LOOP_NANOS;}}
        }
        void finish(){if(playing.isEmpty())return;for(var iterator=playing.entrySet().iterator();iterator.hasNext();){var entry=iterator.next();if(entry.getValue().seen!=frame){CraftEnginePackets.send(client, entry.getKey().remove);iterator.remove();}}}
        synchronized void stop(){for(var source:playing.keySet())CraftEnginePackets.send(client, source.remove);playing.clear();}
    }
    public GrillAmbience(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    public void update(UUID world,BlockPos pos,Object owner,boolean lit,boolean occupied) {
        if(closed)return;
        active.compute(world,(id,chunks)->{
            if(chunks==null){if(!lit)return null;chunks=new ConcurrentHashMap<>();}
            chunks.compute(DisplayTickSampling.chunk(pos.x()>>4,pos.z()>>4),(key,positions)->{
                if(positions==null){if(!lit)return null;positions=new ConcurrentHashMap<>();}
                if(lit&&!closed){var previous=positions.get(pos);if(previous==null||previous.owner!=owner)positions.put(pos,new Source(owner,pos,occupied));else previous.occupied=occupied;}
                else {var previous=positions.get(pos);if(previous!=null&&previous.owner==owner)positions.remove(pos,previous);}
                return positions.isEmpty()?null:positions;
            });
            return chunks.isEmpty()?null:chunks;
        });
        if(closed)active.clear();
    }
    @EventHandler(priority=EventPriority.MONITOR) public void tick(ClientTickEvent event) {
        if(closed||active.isEmpty()&&sessions.isEmpty())return;
        Player player=event.getPlayer();
        if(!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player))return;
        var chunks=active.get(player.getWorld().getUID());
        var id=player.getUniqueId();
        var session=sessions.get(id);
        if(chunks==null){
            if(session!=null&&session.player==player&&sessions.remove(id,session))session.stop();
            return;
        }
        if(session==null||session.player!=player)
            session=sessions.compute(id,(key,old)->old!=null&&old.player==player?old:new Session(player));
        synchronized(session){
            if(closed){session.stop();sessions.remove(id,session);return;}
            session.frame++;
            long now=System.nanoTime();
            var point=player.getLocation();
            int x=point.getBlockX(),z=point.getBlockZ();
            var current=session;
            DisplayTickSampling.nearby(chunks,x,z,(key,positions)->render(current,point,now,key,positions));
            session.finish();
        }
    }
    private void render(Session session,org.bukkit.Location point,long now,long key,Map<BlockPos,Source> positions){
        var player=session.player;
        if(!player.isChunkSent(key))return;
        int x=point.getBlockX(),y=point.getBlockY(),z=point.getBlockZ();
        var random=ThreadLocalRandom.current();
        for(var entry:positions.entrySet()){
            var pos=entry.getKey();var source=entry.getValue();
            int count=DisplayTickSampling.sample(pos.x()-x,pos.y()-y,pos.z()-z,random);
            for(int i=0;i<count;i++){
                if(random.nextInt(3)==0)player.spawnParticle(Particle.SMOKE,pos.x()+.25+random.nextDouble()*.5,pos.y()+.22,pos.z()+.25+random.nextDouble()*.5,0,0,.02,0,1);
                if(random.nextInt(8)==0)player.spawnParticle(Particle.FLAME,pos.x()+.3+random.nextDouble()*.4,pos.y()+.18,pos.z()+.3+random.nextDouble()*.4,0,0,.01,0,1);
            }
            double dx=pos.x()+.5-point.getX(),dy=pos.y()+.35-point.getY(),dz=pos.z()+.5-point.getZ();
            if(source.occupied&&dx*dx+dy*dy+dz*dz<256)session.play(source,now);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent event){sessions.computeIfPresent(event.getPlayer().getUniqueId(),(id,session)->session.player==event.getPlayer()?null:session);}
    @Override public void close(){closed=true;active.clear();sessions.values().forEach(Session::stop);sessions.clear();}
}
