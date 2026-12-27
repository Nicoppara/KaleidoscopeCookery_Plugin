package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.tavern.serving.TavernProtection;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import org.bukkit.*;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Player;
import org.bukkit.event.block.EntityBlockFormEvent;
import java.util.*;
import java.util.concurrent.*;

/** Only loaded target chunks are touched, on their owning regions. */
final class FrostWalker implements AutoCloseable {
    record Frame(Player player,World world,int x,int y,int z,int radius) { }
    static final class Window {
        int minX,maxX,minZ,maxZ,cursor;
        boolean initialized;
        int next(int x,int z,int radius,long[] out) {
            int a=(x-radius)>>4,b=(x+radius)>>4,c=(z-radius)>>4,d=(z+radius)>>4;
            if(!initialized || a!=minX || b!=maxX || c!=minZ || d!=maxZ) { minX=a;maxX=b;minZ=c;maxZ=d;cursor=0;initialized=true; }
            long center=key(x>>4,z>>4); int count=0; out[count++]=center;
            int width=maxX-minX+1,total=width*(maxZ-minZ+1);
            for(int scanned=0;scanned<total && count<4;scanned++) {
                int index=cursor; cursor=(cursor+1)%total;
                long chunk=key(minX+index%width,minZ+index/width); if(chunk!=center) out[count++]=chunk;
            }
            return count;
        }
        boolean spansMultipleTicks() { return initialized && (maxX-minX+1)*(maxZ-minZ+1)>4; }
    }
    private static final class Row {
        volatile Frame latest;
        final Set<Long> queued=ConcurrentHashMap.newKeySet();
        final Window window=new Window();
        final long[] chunkKeys=new long[4];
        int stationaryTicks;
    }
    private static final org.bukkit.block.data.BlockData FROSTED_ICE_DATA = Material.FROSTED_ICE.createBlockData();
    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    private final Map<UUID,Row> rows=new ConcurrentHashMap<>();
    private final Object ice=BlockStateUtils.getBlockOwner(BlockStateUtils.blockDataToBlockState(FROSTED_ICE_DATA));
    private volatile boolean closed;
    FrostWalker(AddonPlugin plugin,WorldLiquorEffectManager effects) { this.plugin=plugin;this.effects=effects; }
    void tick(Player player,int amplifier) {
        if(closed || !player.isOnGround()) { clear(player.getUniqueId()); return; }
        World world=player.getWorld();
        int bx=(int)Math.floor(player.getX()),y=(int)Math.floor(player.getY())-1,bz=(int)Math.floor(player.getZ());
        if(y<world.getMinHeight() || y+1>=world.getMaxHeight()) { clear(player.getUniqueId()); return; }
        int radius=3+amplifier;
        Row row=rows.computeIfAbsent(player.getUniqueId(),id->new Row());
        Frame frame=row.latest;
        boolean moved=frame==null || frame.player!=player || frame.world!=world || frame.x!=bx || frame.y!=y || frame.z!=bz || frame.radius!=radius;
        if(moved) {
            row.latest=frame=new Frame(player,world,bx,y,bz,radius);
            row.stationaryTicks=0;
        } else if(!row.window.spansMultipleTicks() && ++row.stationaryTicks<10) {
            return;
        } else {
            row.stationaryTicks=0;
        }
        if(closed) { row.latest=null;rows.remove(player.getUniqueId(),row);return; }
        // All upstream frost profiles use amplifier zero; four chunks cover that entire disk in one tick.
        // shortcut: larger custom radii sweep chunks over time; use a water-change index if large radii become normal gameplay.
        long[] keys=row.chunkKeys;
        int count=row.window.next(frame.x,frame.z,frame.radius,keys);
        for(int i=0;i<count;i++) {
            long key=keys[i];
            int cx=(int)(key>>32),cz=(int)key;
            if(!world.isChunkLoaded(cx,cz)) continue;
            if(Bukkit.isOwnedByCurrentRegion(world,cx,cz)) freeze(row,world,cx,cz);
            else if(row.queued.add(key)) {
                try { net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,cx,cz,()->{try {freeze(row,world,cx,cz);}finally {row.queued.remove(key);}}); }
                catch(RuntimeException error) { row.queued.remove(key); throw error; }
            }
        }
    }
    private void freeze(Row row,World world,int cx,int cz) {
        Frame frame=row.latest;
        if(closed || !plugin.isEnabled() || frame==null || frame.world!=world || !world.isChunkLoaded(cx,cz)
                || !Bukkit.isOwnedByCurrentRegion(world,cx,cz) || !Bukkit.isOwnedByCurrentRegion(frame.player)
                || !effects.has(frame.player.getUniqueId(),WorldLiquorMotion.FROST)) return;
        int minX=Math.max(cx<<4,frame.x-frame.radius),maxX=Math.min((cx<<4)+15,frame.x+frame.radius);
        int minZ=Math.max(cz<<4,frame.z-frame.radius),maxZ=Math.min((cz<<4)+15,frame.z+frame.radius);
        Object level=BukkitAdaptor.adapt(world).minecraftWorld();
        var protection = Bukkit.getServicesManager().load(ProtectionService.class);
        if (protection == null) return;
        boolean originChecked = false;
        for(int x=minX;x<=maxX;x++) for(int z=minZ;z<=maxZ;z++) {
            int dx=x-frame.x,dz=z-frame.z; if(dx*dx+dz*dz>frame.radius*frame.radius) continue;
            if(row.latest!=frame) return;
            var block=world.getBlockAt(x,frame.y,z);
            if(block.getType()!=Material.WATER || !(((Levelled)block.getBlockData()).getLevel()==0) || !block.getRelative(org.bukkit.block.BlockFace.UP).getType().isAir()) continue;
            if (!originChecked) {
                if (!TavernProtection.allowed(protection, frame.player, Action.FREEZE, frame.player.getLocation())) return;
                originChecked = true;
            }
            Location target = block.getLocation();
            if (!TavernProtection.allowed(protection, frame.player, Action.FREEZE, target)) continue;
            var old=block.getBlockData(); var replacement=block.getState(); replacement.setBlockData(FROSTED_ICE_DATA);
            var event=new EntityBlockFormEvent(frame.player,block,replacement);
            if(!event.callEvent() || closed || row.latest!=frame || !block.getBlockData().equals(old)
                    || !TavernProtection.allowed(protection, frame.player, Action.FREEZE, target)) continue;
            if(event.getNewState().update(true,true) && block.getType()==Material.FROSTED_ICE)
                LevelAccessorProxy.INSTANCE.scheduleTick$0(level,LocationUtils.toBlockPos(new BlockPos(x,frame.y,z)),ice,60);
        }
    }
    void clear(UUID id) { Row row=rows.remove(id); if(row!=null) row.latest=null; }
    static long key(int x,int z) { return ((long)x<<32)|(z&0xffffffffL); }
    @Override public void close() { closed=true; for(Row row:rows.values()) row.latest=null;rows.clear(); }
}
