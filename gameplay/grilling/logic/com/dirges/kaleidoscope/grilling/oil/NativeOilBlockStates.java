package com.dirges.kaleidoscope.grilling.oil;

import java.lang.reflect.*;
import java.util.*;

/** Owns the native getFluidState cache only; CE retains the block/state registry and persistence. */
public final class NativeOilBlockStates implements AutoCloseable {
    private final Field cache;
    private final Field liquid;
    private record Change(Object block,Object before,Object after,boolean liquid){ }
    private final List<Change> changes=new ArrayList<>();
    public NativeOilBlockStates(NativeOilRegistry.Pair pair,Object bucket,Object[] blocks)throws ReflectiveOperationException {
        if(blocks==null||blocks.length!=16)throw new IllegalArgumentException("Oil block cache requires levels 0..15");
        var unique=Collections.newSetFromMap(new IdentityHashMap<>());for(Object block:blocks)if(block==null||!unique.add(block))throw new IllegalArgumentException("Oil block levels must be distinct and non-null");
        ClassLoader loader=pair.source().getClass().getSuperclass().getClassLoader();
        Class<?> blockState=Class.forName("net.minecraft.world.level.block.state.BlockState",false,loader),base=Class.forName("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase",false,loader);
        for(Object block:blocks)if(!blockState.isInstance(block))throw new IllegalArgumentException("Oil cache target is not a native block state");
        cache=base.getDeclaredField("fluidState");cache.setAccessible(true);
        liquid=base.getDeclaredField("liquid");liquid.setAccessible(true);
        Method source=pair.source().getClass().getMethod("getSource",boolean.class),flowing=pair.flowing().getClass().getMethod("getFlowing",int.class,boolean.class);
        Object[] fluids=new Object[16];fluids[0]=source.invoke(pair.source(),false);
        for(int i=1;i<8;i++)fluids[i]=flowing.invoke(pair.flowing(),8-i,false);
        Arrays.fill(fluids,8,16,flowing.invoke(pair.flowing(),8,true));
        var prepared=new ArrayList<Change>();for(int i=0;i<16;i++)prepared.add(new Change(blocks[i],cache.get(blocks[i]),fluids[i],liquid.getBoolean(blocks[i])));
        NativeOilFluidTypes.bind(pair.source(),pair.flowing(),bucket,blocks);
        try{for(var change:prepared){cache.set(change.block,change.after);changes.add(change);liquid.setBoolean(change.block,true);}}
        catch(ReflectiveOperationException|RuntimeException failure){try{close();}catch(RuntimeException cleanup){failure.addSuppressed(cleanup);}throw failure;}
    }
    @Override public void close(){
        RuntimeException error=null;
        for(var change:changes.reversed())try{if(cache.get(change.block)==change.after){liquid.setBoolean(change.block,change.liquid);cache.set(change.block,change.before);}}catch(IllegalAccessException failure){if(error==null)error=new IllegalStateException("Cannot restore oil fluid state cache",failure);else error.addSuppressed(failure);}
        if(error==null)changes.clear();else throw error;
    }
}
