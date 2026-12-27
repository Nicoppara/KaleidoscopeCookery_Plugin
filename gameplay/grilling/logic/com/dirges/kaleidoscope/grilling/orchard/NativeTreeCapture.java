package com.dirges.kaleidoscope.grilling.orchard;

import com.dirges.kaleidoscope.runtime.util.CapturedBlockWrite;
import java.lang.invoke.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.*;
import org.bukkit.*;
import org.bukkit.block.BlockState;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.plugin.Plugin;

/** Propose a tree to Paper's existing region-local capture; the native caller owns events and final placement. */
public final class NativeTreeCapture {
    /** Keep the original proposal checks when the native caller fires its deferred events. */
    public static final class Guard implements Listener,AutoCloseable {
        private record Spot(UUID world,int x,int y,int z){ }
        private static final class Pending {final BooleanSupplier valid;Pending(BooleanSupplier valid){this.valid=valid;}}
        private final Plugin plugin;private final Map<Spot,Pending> pending=new java.util.concurrent.ConcurrentHashMap<>();private volatile boolean closed;
        public Guard(Plugin plugin){this.plugin=Objects.requireNonNull(plugin);}
        private static Spot spot(Location origin){return new Spot(origin.getWorld().getUID(),origin.getBlockX(),origin.getBlockY(),origin.getBlockZ());}
        public boolean watch(Location origin,BooleanSupplier valid){
            var world=origin.getWorld();if(closed||!plugin.isEnabled()||!valid.getAsBoolean()||world==null||!world.isChunkLoaded(origin.getBlockX()>>4,origin.getBlockZ()>>4)||!Bukkit.isOwnedByCurrentRegion(world,origin.getBlockX()>>4,origin.getBlockZ()>>4))return false;
            var key=spot(origin);var token=new Pending(valid);pending.put(key,token);
            try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,origin.getBlockX()>>4,origin.getBlockZ()>>4,()->pending.remove(key,token));return true;}
            catch(RuntimeException error){pending.remove(key,token);if(plugin.isEnabled())plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot watch native pepper tree capture",error);return false;}
        }
        boolean allowed(Location origin,List<BlockState> blocks){
            if(origin.getWorld()==null)return false;var token=pending.get(spot(origin));if(token==null)return true;
            try{if(closed||!plugin.isEnabled()||!token.valid.getAsBoolean())return false;var world=origin.getWorld();
                for(var block:blocks)if(block==null||block.getWorld()!=world||block.getY()<world.getMinHeight()||block.getY()>=world.getMaxHeight()||!world.isChunkLoaded(block.getX()>>4,block.getZ()>>4)||!Bukkit.isOwnedByCurrentRegion(world,block.getX()>>4,block.getZ()>>4))return false;
                return true;
            }catch(RuntimeException|LinkageError error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid pepper tree event proposal",error);return false;}
        }
        @EventHandler(priority=EventPriority.HIGHEST) public void grow(StructureGrowEvent event){if(!allowed(event.getLocation(),event.getBlocks()))event.setCancelled(true);}
        @EventHandler(priority=EventPriority.HIGHEST) public void fertilize(BlockFertilizeEvent event){if(!allowed(event.getBlock().getLocation(),event.getBlocks()))event.setCancelled(true);}
        @Override public void close(){closed=true;pending.clear();}
    }
    public record Change(Object pos,Object state){public Change{Objects.requireNonNull(pos);Objects.requireNonNull(state);}}
    private static final MethodHandle WRITE;
    private static final ThreadLocal<TreeType> TREE_TYPE;
    static{
        try{
            var lookup=MethodHandles.publicLookup();var level=Class.forName("net.minecraft.world.level.Level");var state=Class.forName("net.minecraft.world.level.block.state.BlockState");var pos=Class.forName("net.minecraft.core.BlockPos");
            WRITE=lookup.unreflect(level.getMethod("setBlock",pos,state,int.class)).asType(MethodType.methodType(boolean.class,Object.class,Object.class,Object.class,int.class));
            @SuppressWarnings("unchecked") var treeType=(ThreadLocal<TreeType>)Class.forName("net.minecraft.world.level.block.SaplingBlock").getField("treeTypeRT").get(null);TREE_TYPE=treeType;
        }catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}
    }
    private NativeTreeCapture(){ }
    public static boolean active(Object level){return CapturedBlockWrite.activeStates(level)!=null;}
    public static boolean propose(Object level,List<Change> changes,BooleanSupplier valid){
        try{
            var states=CapturedBlockWrite.activeStates(level);if(states==null)return false;
            boolean applied=apply(states,changes,()->valid.getAsBoolean()&&CapturedBlockWrite.activeStates(level)==states,(pos,state)->{try{return (boolean)WRITE.invokeExact(level,pos,state,3);}catch(Throwable error){throw failure(error);}});
            if(applied)TREE_TYPE.set(TreeType.TREE);return applied;
        }catch(Throwable error){throw failure(error);}
    }
    static boolean apply(Map<Object,Object> states,List<Change> changes,BooleanSupplier valid,BiPredicate<Object,Object> write){
        var undo=new ArrayList<CapturedBlockWrite>();
        try{
            for(var change:changes){
                if(!valid.getAsBoolean())throw new CancellationException("Tree definitions/capture changed");
                var row=new CapturedBlockWrite(states,change.pos,change.state);undo.add(row);boolean accepted;
                try{accepted=write.test(change.pos,change.state);}finally{row.capture();}
                if(!accepted||!row.matches())throw new CancellationException("Native tree capture rejected a cell");
            }
            if(!valid.getAsBoolean())throw new CancellationException("Tree definitions/capture changed");return !changes.isEmpty();
        }catch(RuntimeException|LinkageError error){
            for(int i=undo.size()-1;i>=0;i--)try{undo.get(i).restore();}catch(RuntimeException|LinkageError rollback){error.addSuppressed(rollback);}
            if(error instanceof CancellationException&&error.getSuppressed().length==0)return false;throw error;
        }
    }
    private static RuntimeException failure(Throwable error){return error instanceof RuntimeException value?value:new IllegalStateException("Native tree capture failed",error);}
}
