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
    private record Entry(Object owner, boolean open, IncenseSprite style, Particle nativeAmbient,
                         double offset, double range) {}
    private final Map<UUID, IncenseView> views = new ConcurrentHashMap<>();
    private final KaleidoscopeTavernPlugin plugin;
    private final Map<UUID,ConcurrentMap<Long,ConcurrentMap<BlockPos,Entry>>> sources=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public IncenseParticles(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public boolean active(){return !closed&&plugin.isEnabled();}
    public void remove(UUID world,BlockPos pos,Object owner){publish(world,pos,owner,null);}
    public void update(UUID world,BlockPos pos,Object owner,boolean open,String name,Particle particle,double offset,double range){
        publish(world, pos, owner, new Entry(owner, open, IncenseSprite.from(name), particle, offset, range));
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
    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event) {
        views.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void tick(ClientTickEvent event) {
        var player = event.getPlayer();
        if (closed || !Bukkit.isOwnedByCurrentRegion(player)) return;
        var id = player.getUniqueId();
        var world = player.getWorld().getUID();
        var chunks = sources.get(world);
        if (chunks == null || !active() || !plugin.feature("incense-particles")) {
            var previous = views.remove(id);
            if (previous != null) previous.clear();
            return;
        }
        var at = player.getLocation();
        int x = at.getBlockX(), y = at.getBlockY(), z = at.getBlockZ();
        var random = ThreadLocalRandom.current();
        var current = views.get(id);
        if (current == null && !nearSource(chunks, x, z)) return;
        if (current == null) {
            var user = net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(player);
            if (user == null) return;
            current = new IncenseView(user);
            views.put(id, current);
        }
        var view = current;
        synchronized (view) {
            if (closed) { views.remove(id, view); return; }
            view.advance(x, y, z, (pos, source) -> {
                var bucket = chunks.get(DisplayTickSampling.chunk(pos.x() >> 4, pos.z() >> 4));
                return bucket != null && bucket.get(pos) == source;
            });
            DisplayTickSampling.nearby(chunks, x, z, (key, positions) -> {
                for (var pair : positions.entrySet()) {
                    if (view.full()) return;
                    var pos = pair.getKey();
                    var entry = pair.getValue();
                    int sampled = DisplayTickSampling.sample(pos.x()-x, pos.y()-y, pos.z()-z, random);
                    if (sampled == 0) continue;
                    double cx = pos.x()+.5, cy = pos.y()+.5, cz = pos.z()+.5;
                    if (random.nextInt(3) == 0)
                        view.spawn(pos, entry, entry.style, false, cx, cy, cz);
                    if (!entry.open) continue;
                    for (int i = 0; i < 5 && !view.full(); i++) {
                        double px = cx + random.nextDouble(-16, 16);
                        double py = cy + entry.offset + random.nextDouble() * entry.range;
                        double pz = cz + random.nextDouble(-16, 16);
                        if (entry.nativeAmbient != null) {
                            player.spawnParticle(entry.nativeAmbient, px, py, pz, 1, 0, 0, 0, 0);
                            view.useBudget();
                        } else view.spawn(pos, entry, entry.style, true, px, py, pz);
                    }
                }
            });
            view.flush();
            if (view.empty() && !nearSource(chunks, x, z)) views.remove(id, view);
        }
    }

    private static boolean nearSource(Map<Long, ?> chunks, int x, int z) {
        for (int cx = (x - 31) >> 4; cx <= (x + 31) >> 4; cx++)
            for (int cz = (z - 31) >> 4; cz <= (z + 31) >> 4; cz++)
                if (chunks.containsKey(DisplayTickSampling.chunk(cx, cz))) return true;
        return false;
    }

    @Override public void close() {
        closed = true;
        HandlerList.unregisterAll(this);
        sources.clear();
        views.values().forEach(IncenseView::clear);
        views.clear();
    }
}
