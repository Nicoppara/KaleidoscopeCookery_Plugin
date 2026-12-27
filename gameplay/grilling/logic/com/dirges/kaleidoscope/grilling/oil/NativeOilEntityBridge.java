package com.dirges.kaleidoscope.grilling.oil;

import java.lang.invoke.MethodHandle;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Injected into the server loader: all retained values are JDK/native objects, never plugin callbacks. */
public final class NativeOilEntityBridge {
    public static final AtomicBoolean installed=new AtomicBoolean(),active=new AtomicBoolean(),failed=new AtomicBoolean();
    public static volatile Map<Object,Object> types=Map.of();
    public static volatile Object[] tags=new Object[0];
    public static MethodHandle factory,height,fluidType,push,pushed,vehicle,fallGet,fallSet,trackers,currents;
    public static Class<?> boat;
    private static final Map<Object,WeakReference<Object>> touched=new WeakHashMap<>();
    private NativeOilEntityBridge(){ }
    public static Object accumulator(Object holder,Map<Object,Object> values){
        if(!active.get())return null;Object tag=types.get(holder);if(tag==null)return null;
        try{Object value=values.get(tag);if(value==null){value=factory.invokeExact();values.put(tag,value);}return value;}
        catch(Throwable error){disable(error);return null;}
    }
    public static void after(Object actor,Object interaction){
        if(!active.get())return;
        try{
            boolean inside=false,tracked=false;var values=(Map<?,?>)(Object)currents.invokeExact(interaction);
            for(Object tracker:(Iterable<?>)(Object)trackers.invokeExact(interaction))if(types.containsKey((Object)fluidType.invokeExact(tracker))&&(double)height.invokeExact(tracker)>0){inside=true;break;}
            for(Object tag:tags)if(values.containsKey(tag)){tracked=true;if(inside&&(boolean)pushed.invokeExact(actor))push.invokeExact(interaction,tag,actor,.014d);}
            if(inside){
                if(!boat.isInstance((Object)vehicle.invokeExact(actor))){double distance=(double)fallGet.invokeExact(actor);fallSet.invokeExact(actor,distance*.5d);}
            }
            if(tracked)synchronized(touched){if(active.get()){var previous=touched.get(interaction);if(previous==null||previous.get()!=actor)touched.put(interaction,new WeakReference<>(actor));}}
        }catch(Throwable error){disable(error);}
    }
    public static Map<Object,WeakReference<Object>> drain(){synchronized(touched){var result=new IdentityHashMap<>(touched);touched.clear();return result;}}
    private static void disable(Throwable error){active.set(false);if(failed.compareAndSet(false,true))java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin").log(java.util.logging.Level.SEVERE,"Native oil entity physics stopped after a binding failure",error);}
}
