package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import org.junit.jupiter.api.Test;

class NativeContentBridgeTest {
    @Test void contentFailureStillClosesTheClientSynchronizationBridge(){
        var lifecycle=mock(NativeBridge.class);var content=mock(NativeBridge.class);
        doThrow(new IllegalStateException("content reset failed")).when(content).close();
        assertThrows(IllegalStateException.class,()->new NativeContentBridge(lifecycle,content).close());
        verify(lifecycle).close();
    }
}
