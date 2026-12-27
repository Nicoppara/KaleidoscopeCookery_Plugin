package com.dirges.kaleidoscope.tavern.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.ModuleContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TipsyConfigTest {
    @Test void reloadReadsFractionsAndZeroAndKeepsLastValidValue(@TempDir Path dir) throws Exception {
        var context = mock(ModuleContext.class);
        when(context.dataDirectory()).thenReturn(dir);
        when(context.logger()).thenReturn(Logger.getAnonymousLogger());
        var plugin = new KaleidoscopeTavernPlugin(context);
        var cleanup = ArgumentCaptor.forClass(AutoCloseable.class);
        verify(context).own(cleanup.capture());
        try (var resource = cleanup.getValue()) {
            var config = dir.resolve("config.yml");
            plugin.reloadConfig();
            assertEquals(1f, plugin.tipsyStrength());
            Files.writeString(config, "tipsy-sway-strength: 0.5\n");
            plugin.reloadConfig();
            assertEquals(.5f, plugin.tipsyStrength());
            Files.writeString(config, "tipsy-sway-strength: 6\n");
            plugin.reloadConfig();
            assertEquals(.5f, plugin.tipsyStrength());
            Files.writeString(config, "tipsy-sway-strength: 0\n");
            plugin.reloadConfig();
            assertEquals(0f, plugin.tipsyStrength());
            Files.writeString(config, "long-reach:\n  per-level: 2.5\n  maximum: 4\nfeatures:\n  furniture-seating: false\n");
            plugin.reloadConfig();
            assertEquals(2.5, plugin.extraReach(1));
            assertEquals(4, plugin.extraReach(2));
            assertEquals(false, plugin.feature("furniture-seating"));
            assertEquals(true, plugin.feature("projectile-shatter"));
            Files.writeString(config, "brewing:\n  capacity-mb: 1500\n");
            plugin.reloadConfig();
            assertEquals(4, plugin.extraReach(2));
            assertEquals(false, plugin.feature("furniture-seating"));
            Files.writeString(config, "");
            plugin.reloadConfig();
            assertEquals(6, plugin.extraReach(2));
            assertEquals(true, plugin.feature("furniture-seating"));
        }
    }
}
