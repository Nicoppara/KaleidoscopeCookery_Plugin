package com.dirges.kaleidoscope.grilling.skewers;

import java.lang.invoke.MethodHandle;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ObjLongConsumer;

/** Injected into the server loader; no Bukkit, CE or addon types cross this boundary. */
public final class BookSupportBridge {
    public static final AtomicBoolean installed=new AtomicBoolean(),failed=new AtomicBoolean();
    public static volatile Set<Object> worlds=Set.of();
    public static volatile ObjLongConsumer<Object>[] callbacks;
    public static volatile MethodHandle pack;
    private BookSupportBridge(){ }
    public static void changed(Object level,Object side,Object pos){
        var handlers=callbacks;var selected=pack;if(handlers==null||selected==null||!worlds.contains(level))return;
        try{int direction=((Enum<?>)side).ordinal();if(direction<0||direction>=handlers.length)return;long packed=(long)selected.invokeExact(pos);handlers[direction].accept(level,packed);}
        catch(Throwable error){callbacks=null;if(failed.compareAndSet(false,true))java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin").log(java.util.logging.Level.SEVERE,"Book support physics stopped after a callback failure",error);}
    }
}
