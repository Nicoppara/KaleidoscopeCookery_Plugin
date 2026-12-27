package com.dirges.kaleidoscope.grilling.oil;

import java.lang.invoke.MethodHandle;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Immutable native-state membership; cache refreshes run only from their owning pathfinding context. */
public final class NativeOilPathBridge {
    public static volatile AtomicBoolean active=new AtomicBoolean(),failed=new AtomicBoolean();
    public static volatile Map<Object,Boolean> states=Map.of();
    public static MethodHandle entries,level,blockX,blockZ,cacheOf,world;
    private static volatile Object enabledEpoch=new Object(),disabledEpoch=new Object();
    private static final Map<Object,Object[]> owners=new WeakHashMap<>();
    private NativeOilPathBridge(){ }
    public static boolean allows(boolean original,Object state){return original||active.get()&&states.containsKey(state);}
    public static void invalidate(){enabledEpoch=new Object();disabledEpoch=new Object();}
    public static void context(Object cache,Object actor){
        if(cache==null)return;Object epoch=active.get()?enabledEpoch:disabledEpoch;
        try{
            Object world=level.invokeExact(actor);int x=(int)blockX.invokeExact(actor),z=(int)blockZ.invokeExact(actor);
            synchronized(owners){var previous=owners.get(cache);if(previous==null||previous[0]!=epoch){Object[] values=(Object[])(Object)entries.invokeExact(cache);if(values!=null)Arrays.fill(values,null);previous=new Object[4];owners.put(cache,previous);previous[0]=epoch;}if(previous[1]==null||((WeakReference<?>)previous[1]).get()!=world)previous[1]=new WeakReference<>(world);previous[2]=x>>4;previous[3]=z>>4;}
        }catch(Throwable error){active.set(false);if(failed.compareAndSet(false,true))java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin").log(java.util.logging.Level.SEVERE,"Native oil path cache stopped after a binding failure",error);}
    }
    public static Map<Object,Object[]> drain(){synchronized(owners){var result=new IdentityHashMap<>(owners);owners.clear();return result;}}
}
