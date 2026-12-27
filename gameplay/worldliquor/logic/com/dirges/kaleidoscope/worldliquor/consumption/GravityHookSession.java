package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import java.util.UUID;
import java.util.function.BiFunction;

/** Lifecycle handle for the reverse-gravity native hook. */
public interface GravityHookSession extends AutoCloseable {
    static GravityHookSession install(ClassLoader loader, BiFunction<Object, Object, Object> handler) {
        return WorldLiquorEffectBridge.INSTANCE.installReverseGravity(loader, handler);
    }

    void active(UUID id, boolean value);

    void disableAll();

    boolean ready();

    @Override
    void close();
}
