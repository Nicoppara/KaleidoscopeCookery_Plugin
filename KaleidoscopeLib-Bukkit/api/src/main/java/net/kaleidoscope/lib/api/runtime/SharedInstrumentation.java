package net.kaleidoscope.lib.api.runtime;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.function.BooleanSupplier;

/** Shared by all adapters. Never request JVM attachment or invoke CE's lazy installer. */
public final class SharedInstrumentation {
    private static volatile Instrumentation cached;
    private static volatile boolean stopping;

    /** Only called for final server shutdown. Live unloads must restore transformed classes. */
    public static void beginServerShutdown() {
        stopping = true;
    }

    // All hooks keep the instance they obtained during startup. Scope this view to our hooks:
    // never alter the shared CraftEngine agent or other plugins' instrumentation.
    static Instrumentation forHooks(Instrumentation delegate, BooleanSupplier shuttingDown) {
        return (Instrumentation) Proxy.newProxyInstance(Instrumentation.class.getClassLoader(),
                new Class<?>[]{Instrumentation.class}, (proxy, method, args) -> {
                    String name = method.getName();
                    if (method.getDeclaringClass() == Object.class) {
                        if (name.equals("equals")) return proxy == args[0];
                        if (name.equals("hashCode")) return System.identityHashCode(proxy);
                    }
                    if (shuttingDown.getAsBoolean()) {
                        // Byte Buddy reset first unregisters its transformer, then discovers
                        // loaded targets. Keep deregistration, skip the final JVM safepoints.
                        if (name.equals("getAllLoadedClasses")) return new Class<?>[0];
                        if (name.equals("retransformClasses") || name.equals("redefineClasses")) return null;
                    }
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }

    private SharedInstrumentation() {}

    public static Instrumentation require(Class<?> agentType) {
        Instrumentation current = cached;
        if (current != null) return current;
        return resolve(agentType);
    }

    private static synchronized Instrumentation resolve(Class<?> agentType) {
        if (cached != null) return cached;
        ClassLoader loader = agentType.getClassLoader();
        Instrumentation current = read(loader, "net.momirealms.craftengine.bukkit.plugin.agent.RuntimePatcher", "instrumentation");
        if (current == null && loader != SharedInstrumentation.class.getClassLoader()) {
            current = read(SharedInstrumentation.class.getClassLoader(),
                    "net.momirealms.craftengine.bukkit.plugin.agent.RuntimePatcher", "instrumentation");
        }
        if (current == null) {
            try {
                Class<?> utils = Class.forName("net.momirealms.craftengine.core.util.ReflectionUtils", true, loader);
                if (utils.getField("JNI_IS_AVAILABLE").getBoolean(null)) {
                    current = read(loader, "cn.gtemc.reflection.ImplLookupGetter", "INSTRUMENTATION");
                }
            } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
                // Older CE builds may lack JNI support.
            }
        }
        if (current == null) {
            try {
                current = usable(agentType.getMethod("getInstrumentation").invoke(null));
            } catch (ReflectiveOperationException | LinkageError | SecurityException failure) {
                throw new IllegalStateException("No CraftEngine JNI or existing Byte Buddy instrumentation available for native hooks", failure);
            }
        }
        if (current == null) throw new IllegalStateException("Native hooks require JVM class retransformation");
        cached = forHooks(current, () -> stopping);
        return cached;
    }

    private static Instrumentation read(ClassLoader loader, String type, String name) {
        try {
            var field = Class.forName(type, false, loader).getDeclaredField(name);
            return field.trySetAccessible() ? usable(field.get(null)) : null;
        } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
            return null;
        }
    }

    private static Instrumentation usable(Object value) {
        return value instanceof Instrumentation inst && inst.isRetransformClassesSupported() ? inst : null;
    }
}
