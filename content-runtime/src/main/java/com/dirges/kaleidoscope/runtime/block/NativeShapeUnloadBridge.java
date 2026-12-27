package com.dirges.kaleidoscope.runtime.block;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Lives in CE's loader; only JDK callbacks cross the addon loader boundary. */
public final class NativeShapeUnloadBridge {
    private static final Map<UUID,Runnable> callbacks=new ConcurrentHashMap<>();
    private static AutoCloseable control;
    private NativeShapeUnloadBridge(){ }
    public static synchronized void register(UUID id,Runnable restore,Supplier<AutoCloseable> install){
        Objects.requireNonNull(id);Objects.requireNonNull(restore);Objects.requireNonNull(install);
        if(callbacks.containsKey(id))throw new IllegalStateException("Duplicate shape cleanup registration");
        if(control==null)control=Objects.requireNonNull(install.get());
        callbacks.put(id,restore);
    }
    public static synchronized void unregister(UUID id){
        Runnable removed=callbacks.remove(id);if(removed==null)return;
        if(callbacks.isEmpty()&&control!=null)try{control.close();control=null;}catch(Exception error){callbacks.put(id,removed);throw new IllegalStateException("Cannot reset shape unload hook",error);}
    }
    public static void beforeUnload(){
        RuntimeException failure=null;
        for(var restore:List.copyOf(callbacks.values()))try{restore.run();}catch(RuntimeException error){if(failure==null)failure=new IllegalStateException("Cannot restore addon block shapes before CE unload");failure.addSuppressed(error);}
        if(failure!=null)throw failure;
    }
}
