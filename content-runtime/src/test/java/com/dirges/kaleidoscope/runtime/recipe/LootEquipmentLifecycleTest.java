package com.dirges.kaleidoscope.runtime.recipe;

import com.dirges.kaleidoscope.runtime.compat.EquipmentChangeCompat;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LootEquipmentLifecycleTest {
    private ModulePlugin module(Plugin lib) {
        var module = mock(ModulePlugin.class);
        var context = mock(ModuleContext.class, RETURNS_DEEP_STUBS);
        when(module.context()).thenReturn(context);
        when(module.owner()).thenReturn(lib);
        when(module.isEnabled()).thenReturn(true);
        return module;
    }

    @Test void disablingLibSkipsRebind() { releaseHost(false); }
    @Test void unloadingOneModuleTransfersListener() { releaseHost(true); }

    private void releaseHost(boolean enabled) {
        var lib = mock(Plugin.class);
        when(lib.isEnabled()).thenReturn(true);
        var nether = module(lib);
        var end = module(lib);
        try (var bukkit = mockStatic(Bukkit.class); var events = mockStatic(EquipmentChangeCompat.class)) {
            try {
                var shared = LootEquipment.acquire(nether);
                assertSame(shared, LootEquipment.acquire(end));
                when(lib.isEnabled()).thenReturn(enabled);
                LootEquipment.release(nether);
                verify(end.context(),times(enabled ? 1 : 0)).registerListener(shared);
                if (!enabled) assertThrows(IllegalStateException.class, () -> LootEquipment.acquire(end));
            } finally {
                LootEquipment.release(nether);
                LootEquipment.release(end);
            }
        }
    }
}
