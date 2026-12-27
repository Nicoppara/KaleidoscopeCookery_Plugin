package net.kaleidoscope.lib.bukkit.craftengine;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.*;
import org.junit.jupiter.api.*;

class CraftEngineBridgesTest {
    @TempDir Path temp;
    final List<CraftEngineBridges> adapters = new ArrayList<>();
    @AfterEach void reset() {
        Item.value = null; Item.fail = false; CraftEngine.reloading = false; CraftEngine.fullyLoaded = true;
        CraftEngineItems.catalog = Map.of(); CraftEngineItems.modernBuilds = CraftEngineItems.legacyBuilds = 0;
        adapters.forEach(CraftEngineBridges::close);
    }
    private CraftEngineBridge bridge(String version) {
        Plugin host = mock(Plugin.class), ce = mock(Plugin.class);
        Server server = mock(Server.class); PluginManager plugins = mock(PluginManager.class);
        when(host.getServer()).thenReturn(server); when(server.getPluginManager()).thenReturn(plugins);
        when(plugins.getPlugin("CraftEngine")).thenReturn(ce); when(ce.isEnabled()).thenReturn(true);
        when(ce.getDescription()).thenReturn(new PluginDescriptionFile("CraftEngine", version, "example.Main"));
        when(host.getDescription()).thenReturn(new PluginDescriptionFile("KaleidoscopeLib", System.getProperty("kaleidoscope.version"), "example.Main"));
        when(host.getLogger()).thenReturn(Logger.getLogger("test"));
        when(host.getDataFolder()).thenReturn(temp.resolve(version).toFile());
        when(host.getResource(anyString())).thenAnswer(call -> getClass().getClassLoader().getResourceAsStream(call.getArgument(0)));
        CraftEngineBridges manager = new CraftEngineBridges(); adapters.add(manager);
        return manager.load(host);
    }
    @Test void eachSupportedSeriesUsesVerifiedPublicSignatures() {
        CraftEngineItems.catalog = Map.of(Key.of("test:food"), new Object());
        for (String version : new String[]{"26.5", "26.6.4", "26.7.4", "26.8.2", "26.9", "26.9.1", "26.10", "26.11-SNAPSHOT", "26.12-SNAPSHOT", "26.12.1"}) {
            var bridge = bridge(version); assertTrue(bridge.available());
            assertEquals(5, bridge.capabilities().size()); assertTrue(bridge.createItem("test:missing").isEmpty());
            ItemStack original = mock(ItemStack.class), copy = mock(ItemStack.class);
            when(original.clone()).thenReturn(copy); when(original.getType()).thenReturn(mock(Material.class)); Item.value = original;
            assertSame(copy, bridge.createItem("test:food").orElseThrow());
            assertEquals("test:food", bridge.itemId(original).orElseThrow()); Item.value = null;
        }
        assertEquals(0, CraftEngineItems.legacyBuilds); assertEquals(10, CraftEngineItems.modernBuilds);
    }
    @Test void unsupportedVersionAndInvocationFailureAreNotReportedAsMissingItems() {
        assertEquals(-1, CraftEngineBridges.supportedSeries("0.0.67"));
        assertEquals(-1, CraftEngineBridges.supportedSeries("26.8.1"));
        assertEquals(-1, CraftEngineBridges.supportedSeries("26.13-SNAPSHOT"));
        var old = bridge("0.0.60"); assertFalse(old.available()); assertTrue(old.capabilities().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> old.createItem("test:food"));
        var supported = bridge("26.10"); Item.fail = true;
        assertThrows(IllegalStateException.class, () -> supported.createItem("test:food"));
        assertThrows(IllegalArgumentException.class, () -> supported.createItem("bad key"));
    }
    @Test void reloadingAndInitialLoadingAreDistinctFromMissingItems() {
        var bridge = bridge("26.8.2");
        CraftEngine.fullyLoaded = false; assertFalse(bridge.ready());
        assertThrows(IllegalStateException.class, () -> bridge.createItem("test:food"));
        CraftEngine.fullyLoaded = true; CraftEngine.reloading = true; assertFalse(bridge.ready());
        assertThrows(IllegalStateException.class, bridge::itemIds);
        CraftEngine.reloading = false; CraftEngineItems.catalog = Map.of(Key.of("test:food"), new Object());
        assertEquals(Set.of("test:food"), bridge.itemIds());
        assertThrows(UnsupportedOperationException.class, () -> bridge.itemIds().add("test:bad"));
        CraftEngineItems.catalog = Map.of(); assertTrue(bridge.itemIds().isEmpty());
    }
}
