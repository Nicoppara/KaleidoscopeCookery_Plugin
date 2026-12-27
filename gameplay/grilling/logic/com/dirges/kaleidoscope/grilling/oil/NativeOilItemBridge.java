package com.dirges.kaleidoscope.grilling.oil;

import java.lang.invoke.MethodHandle;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Server-loader helper; selects source item buoyancy without altering canonical fluid classification. */
public final class NativeOilItemBridge {
    public static volatile AtomicBoolean active=new AtomicBoolean(),failed=new AtomicBoolean();
    public static volatile Map<Object,Object> groups=Map.of();
    public static volatile Set<Object> oils=Set.of();
    public static MethodHandle interaction,trackers,height,fluidType,buoyancy,box,world,newPos,setPos,getFluid,fluidHeight,fluidHolder,loaded,owned;
    public static MethodHandle[] bounds;
    private NativeOilItemBridge(){ }
    private static Object group(Object holder){Object value=groups.get(holder);return value==null?holder:value;}
    public static boolean move(Object actor){
        if(!active.get())return false;
        try{
            Object scan=interaction.invokeExact(actor);var values=(Iterable<?>)(Object)trackers.invokeExact(scan);double maximum=0;Object selected=null;boolean mixed=false;
            for(Object tracker:values){double depth=(double)height.invokeExact(tracker);Object group=group((Object)fluidType.invokeExact(tracker));
                if(depth>maximum){maximum=depth;selected=group;mixed=false;}
                else if(depth>0&&depth==maximum&&selected!=null&&group!=selected&&oils.contains(group)!=oils.contains(selected))mixed=true;
            }
            if(!(maximum>(double).1f))return false;
            if(mixed)selected=first(actor,values,maximum);
            if(selected==null||!oils.contains(selected))return false;
            buoyancy.invokeExact(actor);return true;
        }catch(Throwable error){active.set(false);if(failed.compareAndSet(false,true))java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin").log(java.util.logging.Level.SEVERE,"Native oil item buoyancy stopped after a binding failure",error);return false;}
    }
    private static boolean winner(Iterable<?> trackers,Object group,double maximum)throws Throwable{for(Object tracker:trackers)if(group((Object)fluidType.invokeExact(tracker))==group&&(double)height.invokeExact(tracker)==maximum)return true;return false;}
    private static Object first(Object actor,Iterable<?> trackers,double maximum)throws Throwable{
        // Native trackers persist across frames; equal-depth types must use this frame's XYZ encounter order.
        Object area=box.invokeExact(actor);if(area==null)return null;Object level=world.invokeExact(actor);
        int x0=(int)Math.floor((double)bounds[0].invokeExact(area)),y0=(int)Math.floor((double)bounds[1].invokeExact(area)),z0=(int)Math.floor((double)bounds[2].invokeExact(area));
        int x1=(int)Math.ceil((double)bounds[3].invokeExact(area))-1,y1=(int)Math.ceil((double)bounds[4].invokeExact(area))-1,z1=(int)Math.ceil((double)bounds[5].invokeExact(area))-1;
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++)if(!(boolean)loaded.invokeExact(level,cx,cz)||!(boolean)owned.invokeExact(level,cx,cz))return null;
        Object pos=newPos.invokeExact();double bottom=(double)bounds[1].invokeExact(area);
        for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
            setPos.invokeExact(pos,x,y,z);Object state=getFluid.invokeExact(level,pos),group=group((Object)fluidHolder.invokeExact(state));
            if(winner(trackers,group,maximum)&&y+(double)fluidHeight.invokeExact(state,level,pos)>=bottom)return group;
        }
        return null;
    }
}
