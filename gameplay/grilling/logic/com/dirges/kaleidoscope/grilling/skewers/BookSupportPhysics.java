package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.event.*;
import org.bukkit.event.world.ChunkLoadEvent;

/** Native shape changes and neighbor chunk loads wake only the affected loaded books. */
public final class BookSupportPhysics implements Listener,AutoCloseable {
    public record Address(int targetX,int y,int targetZ,int supportX,int supportZ,BlockFace face,int direction){
        public long position(){return new BlockPos(targetX,y,targetZ).asLong();}
        public long chunk(){return RecipeBookSupports.chunk(supportX>>4,supportZ>>4);}
        public Location support(World world){return new Location(world,supportX,y,supportZ);}
    }
    private final RecipeBookSupports index=new RecipeBookSupports();
    private final NativeBookSupport hook;
    public BookSupportPhysics(KaleidoscopeGrillingPlugin plugin){hook=new NativeBookSupport(plugin.getClass().getClassLoader(),index);}
    public static Address address(double x,double y,double z,float yaw){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||Math.abs(x)>=33_554_431||Math.abs(z)>=33_554_431||y< -2048||y>=2048)throw new IllegalArgumentException("Invalid book support anchor");
        int quadrant=Math.floorMod((int)Math.floor((yaw%360f)/90d+.5),4);BlockFace face=switch(quadrant){case 0->BlockFace.SOUTH;case 1->BlockFace.WEST;case 2->BlockFace.NORTH;default->BlockFace.EAST;};int direction=switch(face){case SOUTH->2;case WEST->5;case NORTH->3;default->4;};
        return new Address((int)Math.floor(x+face.getModX()*.5),(int)Math.floor(y),(int)Math.floor(z+face.getModZ()*.5),(int)Math.floor(x-face.getModX()*.5),(int)Math.floor(z-face.getModZ()*.5),face,direction);
    }
    public RecipeBookSupports.Watch subscribe(World world,Address address,Runnable changed){return index.add(BukkitAdaptor.adapt(world).minecraftWorld(),address.position(),address.chunk(),address.direction(),changed);}
    @EventHandler(priority=EventPriority.MONITOR) public void loaded(ChunkLoadEvent event){index.chunkLoaded(BukkitAdaptor.adapt(event.getWorld()).minecraftWorld(),event.getChunk().getX(),event.getChunk().getZ());}
    @EventHandler(priority=EventPriority.MONITOR) public void reload(CraftEngineReloadEvent event){index.refresh();}
    @Override public void close(){try{hook.close();}finally{index.close();}}
}
