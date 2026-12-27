package com.dirges.kaleidoscope.runtime.util;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;

/** Publish a quiet block commit with the native client, neighbour and physics notifications. */
public final class NativeBlockUpdates {
    private NativeBlockUpdates(){ }
    private static final class Binding {
        static final java.lang.reflect.Method SEND;
        static{try{Class<?> state=Class.forName("net.minecraft.world.level.block.state.BlockState");SEND=Class.forName("net.minecraft.world.level.Level").getMethod("notifyAndUpdatePhysics",Class.forName("net.minecraft.core.BlockPos"),Class.forName("net.minecraft.world.level.chunk.LevelChunk"),state,state,state,int.class,int.class);}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    public static boolean publish(Location location,Object before,Object after){
        if(!location.getWorld().isChunkLoaded(location.getBlockX()>>4,location.getBlockZ()>>4)||!Bukkit.isOwnedByCurrentRegion(location))return false;
        var world=BukkitAdaptor.adapt(location.getWorld());var pos=LocationUtils.toBlockPos(location.getBlockX(),location.getBlockY(),location.getBlockZ());
        Object current=BlockGetterProxy.INSTANCE.getBlockState(world.minecraftWorld(),pos);if(current!=after)return false;
        try{Binding.SEND.invoke(world.minecraftWorld(),pos,null,before,after,current,UpdateFlags.UPDATE_ALL,512);return true;}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot publish committed block",error);}
    }
}
