package com.dirges.kaleidoscope.runtime.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;

/** Resolve the installed CE packet ABI once. Never retry a partially written batch. */
public final class CraftEnginePackets {
    private static final MethodHandle SINGLE;
    private static final MethodHandle BATCH;

    static {
        try {
            var lookup = MethodHandles.publicLookup();
            SINGLE = sender(lookup, "sendPacket", Object.class, Object.class);
            BATCH = sender(lookup, "sendPackets", List.class, Object[].class);
        } catch (ReflectiveOperationException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    private CraftEnginePackets() {}

    private static MethodHandle sender(MethodHandles.Lookup lookup, String name, Class<?> oldType, Class<?> newType)
            throws ReflectiveOperationException {
        try {
            var handle = lookup.findVirtual(NetWorkUser.class, name, MethodType.methodType(void.class, newType));
            if (newType == Object[].class) {
                var toArray = lookup.findVirtual(List.class, "toArray", MethodType.methodType(Object[].class));
                return MethodHandles.filterArguments(handle.asFixedArity(), 1, toArray);
            }
            return handle;
        } catch (NoSuchMethodException legacy) {
            var type = MethodType.methodType(void.class, oldType, boolean.class);
            return MethodHandles.insertArguments(lookup.findVirtual(NetWorkUser.class, name, type), 2, false);
        }
    }

    public static void send(NetWorkUser user, Object packet) {
        try {
            SINGLE.invokeExact(user, packet);
        } catch (RuntimeException | Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IllegalStateException("CraftEngine packet delivery failed", error);
        }
    }

    public static void sendAll(NetWorkUser user, List<?> packets) {
        if (packets.isEmpty()) return;
        try {
            BATCH.invokeExact(user, packets);
        } catch (RuntimeException | Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IllegalStateException("CraftEngine packet batch delivery failed", error);
        }
    }
}
