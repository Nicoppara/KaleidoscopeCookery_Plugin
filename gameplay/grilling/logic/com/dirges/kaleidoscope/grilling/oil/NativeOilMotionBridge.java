package com.dirges.kaleidoscope.grilling.oil;

import java.lang.invoke.MethodHandle;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Extend only fluid movement predicates; canonical water flags and other movement advice stay intact. */
public final class NativeOilMotionBridge {
    public static volatile AtomicBoolean active=new AtomicBoolean(),failed=new AtomicBoolean();
    public static volatile Map<Object,Object> types=Map.of();
    public static MethodHandle interaction,trackers,height,fluidType,holder,affected,stand,world,position,blockX,blockZ,loaded,owned,getFluid,threshold,addVelocity,nativeJump,eyes,sensitive;
    public static Class<?> living;
    public static Object rise,floatable;
    private NativeOilMotionBridge(){ }
    private static Iterable<?> values(Object actor)throws Throwable{Object scan=interaction.invokeExact(actor);return (Iterable<?>)(Object)trackers.invokeExact(scan);}
    private static double depth(Object actor)throws Throwable{double result=0;for(Object value:values(actor))if(types.containsKey((Object)fluidType.invokeExact(value)))result=Math.max(result,(double)height.invokeExact(value));return result;}
    private static double maximum(Object actor)throws Throwable{double result=0;for(Object value:values(actor))result=Math.max(result,(double)height.invokeExact(value));return result;}
    private static boolean eligible(Object actor,Object state)throws Throwable{
        Object group=types.get((Object)holder.invokeExact(state));if(group==null||!(boolean)affected.invokeExact(actor)||(boolean)stand.invokeExact(actor,state))return false;
        for(Object value:values(actor))if(types.get((Object)fluidType.invokeExact(value))==group&&(double)height.invokeExact(value)>0)return true;return false;
    }
    public static boolean should(boolean original,Object actor,Object state){if(original||!active.get())return original;try{return eligible(actor,state);}catch(Throwable error){stop(error);return original;}}
    public static boolean water(boolean original,Object actor){
        if(original||!active.get())return original;
        try{if(!(depth(actor)>0))return false;Object level=world.invokeExact(actor);int x=(int)blockX.invokeExact(actor),z=(int)blockZ.invokeExact(actor);if(!(boolean)loaded.invokeExact(level,x>>4,z>>4)||!(boolean)owned.invokeExact(level,x>>4,z>>4))return false;Object pos=position.invokeExact(actor);return eligible(actor,(Object)getFluid.invokeExact(level,pos));}
        catch(Throwable error){stop(error);return original;}
    }
    public static boolean jumpWater(boolean original,Object actor){if(original||!active.get())return original;try{return depth(actor)>0;}catch(Throwable error){stop(error);return original;}}
    private static boolean oilEyes(Object actor)throws Throwable{for(Object value:values(actor))if(types.containsKey((Object)fluidType.invokeExact(value))&&(boolean)eyes.invokeExact(value))return true;return false;}
    public static boolean swimEye(boolean original,Object actor){if(original||!active.get())return original;try{return oilEyes(actor);}catch(Throwable error){stop(error);return original;}}
    public static boolean swimFoot(boolean original,Object state,Object actor){
        if(!active.get())return original;
        try{if(original)return !oilEyes(actor)||!living.isInstance(actor)||!(boolean)sensitive.invokeExact(actor);return types.containsKey((Object)holder.invokeExact(state));}
        catch(Throwable error){stop(error);return original;}
    }
    public static double jumpHeight(double original,Object actor){if(!active.get())return original;try{return depth(actor)>0?maximum(actor):original;}catch(Throwable error){stop(error);return original;}}
    public static boolean shallow(boolean original,Object actor){if(!active.get())return original;try{return depth(actor)>0?maximum(actor)<=(double)threshold.invokeExact(actor):original;}catch(Throwable error){stop(error);return original;}}
    public static void jump(Object actor,Object tag)throws Throwable{
        if(active.get())try{if(depth(actor)>0){addVelocity.invokeExact(actor,rise);return;}}catch(Throwable error){stop(error);}
        nativeJump.invokeExact(actor,tag);
    }
    public static boolean goal(boolean original,Object actor,Object tag){if(original||!active.get()||tag!=floatable)return original;try{return depth(actor)>(double)threshold.invokeExact(actor);}catch(Throwable error){stop(error);return original;}}
    private static void stop(Throwable error){active.set(false);if(failed.compareAndSet(false,true))java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin").log(java.util.logging.Level.SEVERE,"Native oil movement stopped after a binding failure",error);}
}
