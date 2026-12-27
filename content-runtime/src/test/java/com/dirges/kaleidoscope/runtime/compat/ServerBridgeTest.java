package com.dirges.kaleidoscope.runtime.compat;

import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import com.dirges.kaleidoscope.runtime.world.compat.FeatureDecorationBridge;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerBridgeTest {
    @Test void loadsAndReusesBridgesInIsolatedServerLoader() {
        var server = new ClassLoader(ClassLoader.getPlatformClassLoader()) {};
        for (Class<?> source : new Class<?>[]{FeatureDecorationBridge.class, ServerCallbackRegistry.class}) {
            Class<?> bridge = ServerHookManager.injectClass(server, source);
            assertSame(server, bridge.getClassLoader());
            assertEquals(source.getName(), bridge.getName());
            assertSame(bridge, ServerHookManager.injectClass(server, source));
        }
    }

    @Test void registryCallsStayWithTheirServerLoader() throws Exception {
        var first = new ClassLoader(ClassLoader.getPlatformClassLoader()) {};
        var second = new ClassLoader(ClassLoader.getPlatformClassLoader()) {};
        var one = ServerHookManager.ensureRegistryInjected(first).getMethod("get", String.class);
        var two = ServerHookManager.ensureRegistryInjected(second).getMethod("get", String.class);
        Object a = new Object(), b = new Object();
        ServerHookManager.bind(first, "test", a);
        ServerHookManager.bind(second, "test", b);
        assertSame(a, one.invoke(null, "test"));
        assertSame(b, two.invoke(null, "test"));
        ServerHookManager.unbind(first, "test", a);
        assertNull(one.invoke(null, "test"));
        assertSame(b, two.invoke(null, "test"));
    }
}
