package com.dirges.kaleidoscope.runtime.compat;

import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.resources.IdentifierProxy;

/**
 * Abstracts MC 1.21.1-1.21.10 ResourceLocation vs 1.21.11+ Identifier via CraftEngine 26.11 proxies.
 */
public final class MinecraftIdentifiers {
    private MinecraftIdentifiers() { }

    public static Class<?> nativeClass() {
        return IdentifierProxy.CLASS;
    }

    public static Object parse(String id) {
        return IdentifierProxy.INSTANCE.tryParse(id);
    }

    public static Object of(String namespace, String path) {
        return IdentifierProxy.INSTANCE.newInstance(namespace, path);
    }

    public static Object fromKey(Key key) {
        return KeyUtils.toIdentifier(key);
    }

    public static Key toKey(Object nativeIdentifier) {
        return Key.of(namespace(nativeIdentifier), path(nativeIdentifier));
    }

    public static String namespace(Object nativeIdentifier) {
        return IdentifierProxy.INSTANCE.getNamespace(nativeIdentifier);
    }

    public static String path(Object nativeIdentifier) {
        return IdentifierProxy.INSTANCE.getPath(nativeIdentifier);
    }
}
