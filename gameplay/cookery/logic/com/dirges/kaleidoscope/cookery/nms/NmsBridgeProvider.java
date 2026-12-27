package com.dirges.kaleidoscope.cookery.nms;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import org.bukkit.entity.Entity;

/** Compatibility facade for kitchen extensions. Lib owns the active Minecraft revision. */
public final class NmsBridgeProvider {
    private static final NmsBridge BRIDGE = new NmsBridge() {
        @Override public Object litBlockStateProperty() {
            return NativeGameplay.bridge().litBlockStateProperty();
        }

        @Override public Entity bukkitEntity(Object handle) {
            return handle == null ? null : NativeGameplay.bridge().bukkitEntity(handle);
        }

        @Override public Object nmsHandle(Entity entity) {
            return entity == null ? null : NativeGameplay.bridge().entity(entity);
        }
    };

    private NmsBridgeProvider() {}

    public static NmsBridge bridge() {
        return BRIDGE;
    }
}
