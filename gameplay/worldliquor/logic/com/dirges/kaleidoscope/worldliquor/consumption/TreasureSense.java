package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Region-owned loot-key scans publish private packet-only wire cubes; no real entities or inventory reads. */
final class TreasureSense implements Listener,AutoCloseable {
    static final String EFFECT="kaleidoscope_world_liquor:treasure_sense";
    private static final Key OUTLINE=Key.of("show:kaleidoscope_tavern/world_liquor/treasure_outline");
    private static final int STATIONARY_RESCAN_TICKS = 40;
    private static List<Object> markerData(Item model) {
        List<Object> data=new ArrayList<>(8);data.add(EntityFlagPackets.value((byte)0x40));
        DisplayData.ItemDisplayData.ItemStack.addEntityData(model.minecraftItem(),data);
        DisplayData.ItemDisplayData.ItemTransform.addEntityData((byte)0,data);
        DisplayData.GlowColorOverride.addEntityData(0xFFD700,data);
        DisplayData.BrightnessOverride.addEntityData((15<<4)|(15<<20),data);
        DisplayData.Width.addEntityData(1.2f,data);
        DisplayData.Height.addEntityData(1.2f,data);
        DisplayData.ViewRange.addEntityData(0.5f,data);
        return List.copyOf(data);
    }

    private final class Session {
        final Player player;
        final net.momirealms.craftengine.core.entity.player.Player user;
        final AtomicLong version=new AtomicLong();
        final AtomicBoolean scanning=new AtomicBoolean();
        final Map<BlockPos,Integer> markers=new HashMap<>();
        final long[] chunkKeys=new long[16];
        volatile boolean closed;
        UUID world;
        volatile boolean begun;
        int last,lastChunkX,lastChunkZ;
        Session(Player player,net.momirealms.craftengine.core.entity.player.Player user) {this.player=player;this.user=user;}
        void display(Set<BlockPos> blocks, long expectedVersion) {
            List<Object> packets=null;
            synchronized(this) {
                Item model=outline;if(version.get()!=expectedVersion || closed || TreasureSense.this.closed || model==null || user.encoderState()!=ConnectionState.PLAY) return;
                IntArrayList removed=null;
                for(Iterator<Map.Entry<BlockPos,Integer>> it=markers.entrySet().iterator();it.hasNext();) {
                    Map.Entry<BlockPos,Integer> entry=it.next();
                    if(!blocks.contains(entry.getKey())) {
                        if(removed==null) removed=new IntArrayList();
                        removed.add(entry.getValue().intValue());
                        it.remove();
                    }
                }
                if(removed!=null) {
                    packets=new ArrayList<>();
                    packets.add(ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(removed));
                }
                List<Object> data = null;
                for(BlockPos block:blocks) if(!markers.containsKey(block)) {
                    int id=EntityUtils.ENTITY_COUNTER.incrementAndGet();markers.put(block,id);
                    if(packets==null) packets=new ArrayList<>();
                    packets.add(ClientboundAddEntityPacketProxy.INSTANCE.newInstance(id,UUID.randomUUID(),block.x()+.5,block.y()+.5,block.z()+.5,0,0,EntityTypesProxy.ITEM_DISPLAY,0,Vec3Proxy.ZERO,0));
                    if (data == null) data = markerData(model);
                    packets.add(ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(id,data));
                }
            }
            if(packets!=null && !closed && !TreasureSense.this.closed && user.isOnline() && user.encoderState()==ConnectionState.PLAY) CraftEnginePackets.sendAll(user, packets);
        }
        void reset() {
            IntArrayList ids=null;
            synchronized(this) {
                version.incrementAndGet();
                if(!markers.isEmpty()) {ids=new IntArrayList(markers.values());markers.clear();}
                begun=false;
            }
            if(ids!=null && user.isOnline() && user.encoderState()==ConnectionState.PLAY) CraftEnginePackets.send(user, ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids));
        }
        void align(UUID current) {
            boolean mismatch;
            synchronized(this) { mismatch=!current.equals(world); if(mismatch) world=current; }
            if(mismatch) reset();
        }
        void close() {closed=true;reset();}
    }
    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    private final Map<UUID,Session> sessions=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile Item outline;
    private volatile boolean closed;
    TreasureSense(AddonPlugin plugin,WorldLiquorEffectManager effects) {this.plugin=plugin;this.effects=effects;net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this);}
    @EventHandler(priority=EventPriority.MONITOR)
    public void reload(CraftEngineReloadEvent event) {
        outline=Item.byId(OUTLINE);if(outline!=null && outline.isEmpty()) outline=null;
        for(Session session:sessions.values()) session.reset();reported.set(false);
    }
    void tick(LivingEntity actor,int tick) {
        if(closed || !(actor instanceof Player player) || !effects.has(player.getUniqueId(),EFFECT) || CraftEngine.instance().isReloading()) return;
        if(outline==null) return;
        Session row=sessions.get(player.getUniqueId());
        if(row==null || row.player!=player) {
            var user=BukkitAdaptor.adapt(player);if(user==null || user.isFakePlayer()) return;
            Session fresh=new Session(player,user),old=sessions.put(player.getUniqueId(),fresh);if(old!=null) old.close();row=fresh;
        }
        if(closed) {clear(player);return;}
        World world=player.getWorld();
        row.align(world.getUID());
        if(row.user.encoderState()!=ConnectionState.PLAY) {row.reset();return;}
        int bx=(int)Math.floor(player.getX()),by=(int)Math.floor(player.getY()),bz=(int)Math.floor(player.getZ());
        int cx=bx>>4,cz=bz>>4;
        boolean chunkChanged=!row.begun || cx!=row.lastChunkX || cz!=row.lastChunkZ;
        if(!chunkChanged && tick-row.last<STATIONARY_RESCAN_TICKS) return;
        if(!row.scanning.compareAndSet(false,true)) return;
        row.begun=true;row.last=tick;row.lastChunkX=cx;row.lastChunkZ=cz;scan(row,world,bx,by,bz);
    }
    private void scan(Session row,World world,int bx,int by,int bz) {
        BlockPos center=new BlockPos(bx,by,bz);
        long version=row.version.incrementAndGet();
        long[] keys=row.chunkKeys;int chunkCount=0;
        for(int x=(bx-24)>>4;x<=(bx+24)>>4;x++) for(int z=(bz-24)>>4;z<=(bz+24)>>4;z++) if(world.isChunkLoaded(x,z)) keys[chunkCount++]=(((long)x)<<32)|(z&0xffffffffL);
        if(chunkCount==0) {try { row.display(Set.of(),version); } finally { row.scanning.set(false); }return;}
        Set<BlockPos> found=ConcurrentHashMap.newKeySet();
        AtomicInteger remaining=new AtomicInteger(chunkCount);AtomicBoolean failed=new AtomicBoolean();
        Runnable finish=()->{
            if(remaining.decrementAndGet()!=0) return;
            if (!SafeScheduler.runEntity(plugin, row.player, () -> {
                try {
                    if(closed || row.closed || failed.get() || row.version.get()!=version || !effects.has(row.player.getUniqueId(),EFFECT) || row.player.getWorld()!=world) return;
                    BlockPos current=new BlockPos((int)Math.floor(row.player.getX()),(int)Math.floor(row.player.getY()),(int)Math.floor(row.player.getZ()));
                    found.removeIf(block->!TreasureAccess.within(current,block));row.display(found,version);
                } finally {row.scanning.set(false);}
            }, () -> row.scanning.set(false))) row.scanning.set(false);
        };
        for(int i=0;i<chunkCount;i++) {
            int cx=(int)(keys[i]>>32),cz=(int)keys[i];
            Runnable work=()->{
                try {
                    if(!closed && !row.closed && row.version.get()==version && world.isChunkLoaded(cx,cz) && Bukkit.isOwnedByCurrentRegion(world,cx,cz)) {
                        TreasureAccess.collect(world, cx, cz, center, found);
                    }
                } catch(RuntimeException error) {failed.set(true);if(reported.compareAndSet(false,true)) plugin.getLogger().log(java.util.logging.Level.WARNING,"Treasure scan failed; previous markers retained",error);}
                finally {finish.run();}
            };
            if(Bukkit.isOwnedByCurrentRegion(world,cx,cz)) work.run();
            else try {net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,cx,cz,work);}catch(org.bukkit.plugin.IllegalPluginAccessException disabled){failed.set(true);finish.run();}
        }
    }
    void changed(LivingEntity actor) {if(!effects.has(actor.getUniqueId(),EFFECT)) clear(actor);}
    void clear(LivingEntity actor) {Session row=sessions.get(actor.getUniqueId());if(row!=null && row.player==actor && sessions.remove(actor.getUniqueId(),row)) row.close();}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void teleport(PlayerTeleportEvent event) {clear(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR) public void world(PlayerChangedWorldEvent event) {clear(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR) public void respawn(PlayerRespawnEvent event) {clear(event.getPlayer());}
    @Override public void close() {closed=true;org.bukkit.event.HandlerList.unregisterAll(this);for(Session row:sessions.values()) row.close();sessions.clear();}
}
