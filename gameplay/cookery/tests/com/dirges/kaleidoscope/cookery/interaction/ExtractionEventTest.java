package com.dirges.kaleidoscope.cookery.interaction;

import com.dirges.kaleidoscope.cookery.stations.events.ShawarmaExtractEvent;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import org.bukkit.Bukkit;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExtractionEventTest {
    @Test void rejectsNestedExtractionAndReleasesGuardAfterCancellationOrRemoval() {
        var source = mock(BlockEntity.class);
        var event = mock(ShawarmaExtractEvent.class);
        var nested = mock(ShawarmaExtractEvent.class);
        var manager = mock(PluginManager.class);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            when(event.isCancelled()).thenReturn(true, false);
            doAnswer(call -> {
                assertFalse(EventUtils.allowExtraction(source, nested));
                return null;
            }).when(manager).callEvent(event);
            assertFalse(EventUtils.allowExtraction(source, event));
            assertFalse(EventUtils.allowExtraction(source, event));
            verify(manager, times(2)).callEvent(event);
            verify(manager, never()).callEvent(nested);
            verify(source).isValid();
        }
    }
}
