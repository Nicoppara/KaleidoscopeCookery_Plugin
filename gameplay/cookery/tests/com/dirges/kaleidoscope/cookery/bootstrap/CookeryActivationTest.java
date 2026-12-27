package com.dirges.kaleidoscope.cookery.bootstrap;

import net.kaleidoscope.lib.api.ModuleContext;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class CookeryActivationTest {
    @Test void kitchenEffectsCanStartOnActivationThread() {
        var context=mock(ModuleContext.class);
        var kitchen=new KaleidoscopeCookeryPlugin(context);
        assertFalse(kitchen.isEnabled());
        when(context.initializing()).thenReturn(true);
        assertTrue(kitchen.isEnabled());
        when(context.initializing()).thenReturn(false);
        when(context.active()).thenReturn(true);
        assertTrue(kitchen.isEnabled());
        when(context.active()).thenReturn(false);
        assertFalse(kitchen.isEnabled());
    }
}
