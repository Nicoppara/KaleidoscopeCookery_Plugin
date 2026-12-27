package com.dirges.kaleidoscope.grilling.oil;

import java.lang.invoke.MethodHandle;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Server-loader breath context; idle frames retain no actor and allocate no per-tick state. */
public final class NativeOilLivingBridge {
    public static volatile AtomicBoolean active=new AtomicBoolean(),failed=new AtomicBoolean();
    public static volatile Map<Object,Object> types=Map.of();
    public static MethodHandle world,eyeY,blockX,blockZ,alive,vehicle,boatUnderwater,entityBox,newPos,setPos,getFluid,fluidHeight,fluidHolder,loaded,owned;
    public static MethodHandle[] bounds;
    public static Class<?> boat;
    private static final ThreadLocal<Object[]> context=ThreadLocal.withInitial(()->new Object[5]);
    private NativeOilLivingBridge(){ }
    public static boolean begin(Object actor){
        if(!active.get())return false;var frame=context.get();
        if(frame[0]!=null){var child=(Object[])frame[3];if(child==null){child=new Object[5];child[2]=frame;frame[3]=child;}frame=child;context.set(frame);}
        frame[0]=actor;frame[1]=false;return true;
    }
    public static void end(Object actor){var frame=context.get();if(frame[0]!=actor)return;frame[0]=null;frame[1]=false;if(frame[2]!=null)context.set((Object[])frame[2]);}
    public static void sample(Object actor){
        if(!active.get())return;var frame=context.get();if(frame[0]!=actor)return;frame[1]=false;
        try{
            if(!(boolean)alive.invokeExact(actor))return;double y=(double)eyeY.invokeExact(actor);Object mount=vehicle.invokeExact(actor);
            if(boat.isInstance(mount)&&!(boolean)boatUnderwater.invokeExact(mount)){Object area=entityBox.invokeExact(mount);if((double)bounds[1].invokeExact(area)<=y&&(double)bounds[4].invokeExact(area)>=y)return;}
            Object level=world.invokeExact(actor);int x=(int)blockX.invokeExact(actor),z=(int)blockZ.invokeExact(actor),cy=(int)Math.floor(y);
            if(!(boolean)loaded.invokeExact(level,x>>4,z>>4)||!(boolean)owned.invokeExact(level,x>>4,z>>4))return;
            Object pos=frame[4];if(pos==null){pos=newPos.invokeExact();frame[4]=pos;}setPos.invokeExact(pos,x,cy,z);Object state=getFluid.invokeExact(level,pos);
            frame[1]=types.containsKey((Object)fluidHolder.invokeExact(state))&&cy+(double)fluidHeight.invokeExact(state,level,pos)>y;
        }catch(Throwable error){active.set(false);if(failed.compareAndSet(false,true))java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin").log(java.util.logging.Level.SEVERE,"Native oil breathing stopped after a binding failure",error);}
    }
    private static boolean oil(Object actor){if(!active.get())return false;var frame=context.get();return frame[0]==actor&&Boolean.TRUE.equals(frame[1]);}
    public static boolean eye(boolean original,Object actor){return original||oil(actor);}
    public static boolean waterBreather(boolean original,Object actor){return original&&!oil(actor);}
    public static boolean refill(boolean original,Object actor){return original&&!oil(actor);}
    public static boolean dismount(boolean original,Object actor){return original&&!oil(actor);}
}
