package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.*;
import net.kaleidoscope.lib.api.cookery.CookeryService;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import net.kaleidoscope.lib.core.*;
import io.papermc.paper.threadedregions.scheduler.*;
import org.bukkit.Server;
import org.bukkit.command.SimpleCommandMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleArtifactsTest {
    private static final String VERSION = System.getProperty("kaleidoscope.version");
    @TempDir Path temp;
    @Test void gameplayArtifactsDeclareDependenciesAndKeepTheirOwnResources() throws Exception {
        Host host = new Host(true);
        try (ModuleManager manager = new ModuleManager(temp, host)) {
            copy("Grilling");
            assertThrows(ExecutionException.class, () -> manager.loadAll().get(10, TimeUnit.SECONDS));
            assertTrue(host.contexts.isEmpty());
            copy("Cookery"); copy("Tavern");
            for (String name : List.of("Cookery", "Grilling", "Tavern")) {
                Path jar = temp.resolve("Kaleidoscope" + name + "Module-" + VERSION + ".jar");
                var descriptor = ModuleDescriptor.read(jar);
                assertEquals(VERSION, descriptor.version());
                assertEquals(name.equals("Cookery") ? Set.of() : Set.of("cookery"), descriptor.dependencies());
                assertEquals("1.21.2", descriptor.minMinecraft());
                try (var zip = new java.util.jar.JarFile(jar.toFile())) {
                    assertNull(zip.getEntry("plugin.yml"));
                    assertNotNull(zip.getEntry("META-INF/services/net.kaleidoscope.lib.api.KaleidoscopeModule"));
                    if (name.equals("Cookery")) {
                        assertNotNull(zip.getEntry("config.yml"));
                        assertNotNull(zip.getEntry("com/dirges/kaleidoscope/cookery/stations/PotController.class"));
                        assertTrue(zip.stream().noneMatch(e -> e.getName().startsWith("com/dirges/kaleidoscope/cookery/nms/v")));
                        var provider = zip.getEntry("com/dirges/kaleidoscope/cookery/nms/NmsBridgeProvider$1.class");
                        assertNotNull(provider);
                        try (var bytecode = zip.getInputStream(provider)) {
                            var code = new String(bytecode.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
                            assertTrue(code.contains("net/kaleidoscope/lib/api/nativebridge/GameplayNativeBridge"));
                            assertFalse(code.contains("Serverbound"));
                            assertFalse(code.contains("java/lang/reflect"));
                        }
                    } else {
                        assertEquals(21, descriptor.javaVersion());
                        assertNotNull(zip.getEntry("pack.zip"));
                        assertNull(zip.getEntry("datapack.zip"));
                        assertTrue(descriptor.capabilities().contains("native_resources"));
                        var index=zip.getEntry("native-content/index.txt");assertNotNull(index);
                        try(var input=zip.getInputStream(index)) {
                            for(String path:new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().toList())
                                assertNotNull(zip.getEntry("native-content/"+path),path);
                        }
                        assertNull(zip.getEntry("com/dirges/kaleidoscope/runtime/plugin/AddonPlugin.class"));
                        assertTrue(zip.stream().noneMatch(e->e.getName().startsWith("com/fren_gor/")||e.getName().contains("antigrieflib")));
                    }
                }
            }
        }
        assertTrue(host.contexts.isEmpty());
    }
    @Test void missingCraftEngineIsRejectedBeforeCreatingModuleContext() throws Exception {
        copy("Cookery"); Host host = new Host(false);
        try (ModuleManager manager = new ModuleManager(temp, host)) {
            var failure = assertThrows(ExecutionException.class, () -> manager.loadAll().get(10, TimeUnit.SECONDS));
            assertTrue(failure.getCause().getMessage().contains("CraftEngine capabilities"));
            assertTrue(host.contexts.isEmpty());
        }
    }
    private void copy(String name) throws Exception {
        String file = "Kaleidoscope" + name + "Module-" + VERSION + ".jar";
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/module-fixtures/" + file))) {
            Files.copy(stream, temp.resolve(file));
        }
    }
    private static final class Host implements ModuleHost {
        final KaleidoscopeLibPlugin plugin = mock(KaleidoscopeLibPlugin.class);
        final Map<String, BukkitModuleContext> contexts = new ConcurrentHashMap<>();
        final boolean ceAvailable;
        Host(boolean ceAvailable) {
            this.ceAvailable = ceAvailable;
            Server server = mock(Server.class); SimpleCommandMap commands = mock(SimpleCommandMap.class);
            GlobalRegionScheduler global = mock(GlobalRegionScheduler.class);
            CraftEngineBridge ce = mock(CraftEngineBridge.class);
            when(plugin.getServer()).thenReturn(server); when(server.getCommandMap()).thenReturn(commands);
            when(commands.getKnownCommands()).thenReturn(new HashMap<>());
            when(server.getGlobalRegionScheduler()).thenReturn(global);
            when(global.runAtFixedRate(eq(plugin), any(), anyLong(), anyLong())).thenReturn(mock(ScheduledTask.class));
            when(plugin.contexts()).thenReturn(contexts); when(plugin.craftEngine()).thenReturn(ce);
            when(ce.available()).thenReturn(ceAvailable); when(ce.version()).thenReturn("26.9.1");
            when(ce.onReload(any())).thenAnswer(call -> (AutoCloseable) () -> {});
        }
        public String minecraftVersion() { return "26.3"; }
        public Logger logger() { return Logger.getLogger("module-artifacts-test"); }
        public Set<String> craftEngineCapabilities() {
            return ceAvailable ? Set.of("ITEMS", "ITEM_IDS", "RELOAD_EVENTS", "CONTENT_STATE", "ITEM_CATALOG") : Set.of();
        }
        public NativeBridge nativeBridge() {
            return new NativeBridge() {
                public String version() { return "test"; }
                public Set<String> capabilities() { return Set.of("damage_types","client_registry_sync","native_resources"); }
                public PreparedMutation prepare(List<DamageTypeDefinition> values) { return new PreparedMutation() { public void commit() {} public void rollback() {} }; }
                public CompletionStage<Void> pauseClients() { return CompletableFuture.completedFuture(null); }
                public void resumeClients() {}
                public void close() {}
            };
        }
        public CompletionStage<Void> global(Runnable action) {
            try { action.run(); return CompletableFuture.completedFuture(null); }
            catch (Throwable failure) { return CompletableFuture.failedFuture(failure); }
        }
        public ManagedContext context(ModuleDescriptor descriptor, Path directory, Map<String, ManagedContext> candidates) {
            return new BukkitModuleContext(plugin, descriptor, directory, candidates);
        }
    }
}
