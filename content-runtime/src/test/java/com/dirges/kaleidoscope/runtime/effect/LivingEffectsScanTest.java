package com.dirges.kaleidoscope.runtime.effect;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import java.util.Set;
import net.kaleidoscope.lib.api.ModuleContext;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Test;

class LivingEffectsScanTest {
    @Test void validatesSettingsBeforeApplyingEitherFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var plugin = mock(EffectModule.class);
        var host = mock(org.bukkit.plugin.Plugin.class);
        when(plugin.owner()).thenReturn(host);
        when(host.getConfig()).thenReturn(new org.bukkit.configuration.file.YamlConfiguration());
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        var effects = new LivingEffects(plugin, new NamespacedKey("test", "effects")) {
            double cap;
            protected Set<String> supported() { return Set.of("test:example"); }
            protected void changed(LivingEntity actor) {}
            protected void tick(LivingEntity actor, int tick) {}
            @Override protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection yaml) {
                double value = limit(yaml, "test:example", "cap", 0, 0, 1);
                return () -> cap = value;
            }
        };
        var file = dir.resolve("effects.yml");
        java.nio.file.Files.writeString(file, "effects: {'test:example': {cap: 0.3}}");
        effects.reloadSettings(() -> {});
        assertEquals(.3, effects.cap);
        java.nio.file.Files.writeString(file, "effects: {'test:example': {cap: 2}}");
        assertThrows(IllegalArgumentException.class, () -> effects.reloadSettings(() -> fail("invalid effect settings")));
        java.nio.file.Files.writeString(file, "effects: {'test:example': {cap: 0.7}}");
        assertThrows(IllegalStateException.class, () -> effects.reloadSettings(() -> {throw new IllegalStateException();}));
        assertEquals(.3, effects.cap);
        effects.reloadSettings(() -> {});
        assertEquals(.7, effects.cap);
    }

    @Test void hostSwitchOverridesModuleSettings() {
        var config = new org.bukkit.configuration.file.YamlConfiguration();
        var ids = Set.of("test:example");
        assertFalse(EffectPolicy.rules(config, ids, false).get("test:example").enabled());
        assertTrue(EffectPolicy.rules(config, ids, true).get("test:example").enabled());
        config.set("enabled", false);
        assertFalse(EffectPolicy.rules(config, ids, true).get("test:example").enabled());
    }

    @Test void ordinarySpawnsDoNotQueueRestoresAndForeignDataIsNotRead() {
        var plugin = mock(EffectModule.class);
        var context = mock(ModuleContext.class, RETURNS_DEEP_STUBS);
        when(plugin.context()).thenReturn(context);
        when(plugin.isEnabled()).thenReturn(true);
        var key = new NamespacedKey("test", "active_effects");
        var effects = new LivingEffects(plugin, key) {
            protected Set<String> supported() { return Set.of(); }
            protected void changed(LivingEntity actor) { }
            protected void tick(LivingEntity actor, int tick) { }
        };
        var event = mock(EntityAddToWorldEvent.class);
        var actor = mock(LivingEntity.class);
        var data = mock(PersistentDataContainer.class);
        when(event.getEntity()).thenReturn(actor);
        when(actor.getPersistentDataContainer()).thenReturn(data);
        try (var server = mockStatic(Bukkit.class)) {
            server.when(() -> Bukkit.isOwnedByCurrentRegion(actor)).thenReturn(true);
            effects.added(event);
            verify(context, never()).scheduler();
            when(data.has(key)).thenReturn(true);
            effects.added(event);
            verify(context).scheduler();
            server.when(() -> Bukkit.isOwnedByCurrentRegion(actor)).thenReturn(false);
            effects.added(event);
            verify(context, times(2)).scheduler();
            verify(actor, times(2)).getPersistentDataContainer();
        }
    }
}
