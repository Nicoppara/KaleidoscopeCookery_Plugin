package com.dirges.kaleidoscope.grilling.rack;

import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;

/** Native menu identity is the index; unrelated inventories do not enter plugin code. */
public final class AdvancedRackFeedbackBridge {
    public static final ConcurrentMap<Object,Supplier<Runnable>> menus=new ConcurrentHashMap<>();
    public static final ConcurrentMap<Object,BooleanSupplier> guards=new ConcurrentHashMap<>();
    private AdvancedRackFeedbackBridge(){ }
    public static Runnable begin(Object menu){var callback=menus.get(menu);if(callback==null)return null;try{return callback.get();}catch(RuntimeException error){return null;}}
    public static void finish(Runnable callback,Throwable failure){if(callback!=null&&failure==null)try{callback.run();}catch(RuntimeException error){/* Sound failure must not break a committed inventory operation. */}}
    public static boolean valid(Object menu,boolean original){if(!original)return false;var guard=guards.get(menu);if(guard==null)return true;try{return guard.getAsBoolean();}catch(RuntimeException invalid){return false;}}
}
