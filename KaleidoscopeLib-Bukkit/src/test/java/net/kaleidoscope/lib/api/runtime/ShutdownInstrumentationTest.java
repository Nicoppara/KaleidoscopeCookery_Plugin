package net.kaleidoscope.lib.api.runtime;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.instrument.UnmodifiableClassException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShutdownInstrumentationTest {
    @Test void onlyFinalShutdownSkipsRestoration() throws Exception {
        var real = mock(Instrumentation.class);
        var transformer = mock(ClassFileTransformer.class);
        var stopping = new AtomicBoolean();
        var hooks = SharedInstrumentation.forHooks(real, stopping::get);
        when(real.getAllLoadedClasses()).thenReturn(new Class<?>[] {String.class});
        when(real.removeTransformer(transformer)).thenReturn(true);
        assertArrayEquals(new Class<?>[] {String.class}, hooks.getAllLoadedClasses());
        hooks.retransformClasses(String.class);
        hooks.redefineClasses();
        assertTrue(hooks.removeTransformer(transformer));
        stopping.set(true);
        assertEquals(0, hooks.getAllLoadedClasses().length);
        hooks.retransformClasses(String.class);
        hooks.redefineClasses();
        assertTrue(hooks.removeTransformer(transformer));
        verify(real).getAllLoadedClasses();
        verify(real).retransformClasses(String.class);
        verify(real).redefineClasses();
        verify(real, times(2)).removeTransformer(transformer);
    }

    @Test void liveFailurePreservesAgentException() throws Exception {
        var real = mock(Instrumentation.class);
        doThrow(UnmodifiableClassException.class).when(real).retransformClasses(String.class);
        var hooks = SharedInstrumentation.forHooks(real, () -> false);
        assertThrows(UnmodifiableClassException.class, () -> hooks.retransformClasses(String.class));
    }
}
