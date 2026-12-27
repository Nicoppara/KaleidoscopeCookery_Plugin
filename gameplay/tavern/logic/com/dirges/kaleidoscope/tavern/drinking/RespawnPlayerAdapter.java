package com.dirges.kaleidoscope.tavern.drinking;

import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** JDK-only code injected into the server loader; pending completions retain no plugin callback. */
public final class RespawnPlayerAdapter {
    public static final AtomicBoolean installed=new AtomicBoolean();
    public static final AtomicReference<Consumer<Object>> handler=new AtomicReference<>();
    private RespawnPlayerAdapter(){ }
    public static Consumer<Object> wrap(Consumer<Object> original) {
        if (handler.get() == null) return original;
        if (original == null) return RespawnPlayerAdapter::restored;
        return actor -> {
            try {
                restored(actor);
            } finally {
                original.accept(actor);
            }
        };
    }

    public static void restored(Object actor) {
        var callback = handler.get();
        if (callback != null) callback.accept(actor);
    }
}
