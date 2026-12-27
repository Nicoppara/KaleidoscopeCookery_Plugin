package com.dirges.kaleidoscope.grilling.skewers;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Injected into the server loader; the active addon callback is removed before its loader is retired. */
public final class HotFoodPackBridge {
    public static final AtomicReference<Consumer<Object>> handler=new AtomicReference<>();
    private HotFoodPackBridge(){ }
    public static void apply(Object context){var callback=handler.get();if(callback!=null)callback.accept(context);}
}
