package net.kaleidoscope.lib.core;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.jar.*;
import java.util.logging.Logger;
import javax.tools.ToolProvider;
import net.kaleidoscope.lib.api.*;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class ModuleManagerTest {
    @TempDir Path temp;
    final Host host = new Host();
    ModuleManager manager;
    @BeforeEach void start() throws Exception { manager = new ModuleManager(temp.resolve("modules"), host); }
    @AfterEach void stop() { manager.close(); }
    @Test void reloadTargetsActiveModulesAndIsolatesFailures() throws Exception {
        jar("bad", "", "", "public void onReloadConfig(){throw new IllegalArgumentException(\"invalid config\");}");
        jar("good", "bad", "", "public void onReloadConfig(){}");
        manager.loadAll().get(10, TimeUnit.SECONDS);
        assertThrows(IllegalArgumentException.class, () -> manager.reloadConfig("missing"));
        assertEquals(List.of("good"), manager.reloadConfig("GOOD").updated());
        var report = manager.reloadConfig("all");
        assertEquals(List.of("good"), report.updated());
        assertEquals(List.of("bad (invalid config)"), report.failed());
        assertEquals(2, manager.modules().size());
        assertFalse(manager.busy());
    }

    @Test void emptyHostWorksWithoutCookery() throws Exception {
        assertTrue(manager.loadAll().get(10, TimeUnit.SECONDS).loaded().isEmpty());
        assertTrue(manager.modules().isEmpty());
    }
    @Test void startupRegistrationRunsBeforeReturningToPluginEnable()throws Exception {
        jar("startup","","","");
        var result=manager.loadStartup();assertTrue(result.isDone());
        assertEquals(List.of("startup"),result.get().loaded());
        assertEquals(1,host.contexts.get("startup").activationEntries);
        assertFalse(host.contexts.get("startup").activating);
    }
    @Test void failedAsynchronousPreparationDoesNotPublishAndRequiresRecovery() throws Exception {
        jar("prepare", "", "", "public boolean activationRequiresRestartOnFailure(){return true;} public java.util.concurrent.CompletionStage<Void> onPrepare(){return java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException(\"resource reload failed\"));}");
        assertLoadFails("resource reload failed");
        assertTrue(manager.modules().isEmpty());
        assertTrue(host.contexts.get("prepare").closed);
        assertFalse(manager.busy());
        assertLoadFails("restart required");
    }
    @Test void ordersDependenciesAndIgnoresRepeatedLoads() throws Exception {
        jar("z_kitchen", "", "", ""); jar("a_addon", "z_kitchen", "", "");
        assertEquals(List.of("z_kitchen", "a_addon"), manager.loadAll().get(10, TimeUnit.SECONDS).loaded());
        assertEquals(List.of("z_kitchen", "a_addon"), host.activated);
        assertTrue(manager.loadAll().get(10, TimeUnit.SECONDS).loaded().isEmpty());
        assertEquals(2, manager.modules().size());
    }
    @Test void missingDependencyAndCycleHaveNoSideEffects() throws Exception {
        jar("addon", "missing", "", ""); assertLoadFails("Missing module dependency"); assertTrue(host.contexts.isEmpty());
        jar("missing", "addon", "", ""); assertLoadFails("Cyclic module dependency"); assertTrue(host.contexts.isEmpty());
    }
    @Test void changedAndMissingJarsNeverUnloadActiveModules() throws Exception {
        Path file = jar("kitchen", "", "", ""); manager.loadAll().get(10, TimeUnit.SECONDS);
        jar("kitchen", "", "", "public void declare(ModuleRegistrar r) { }");
        assertEquals(1, manager.loadAll().get(10, TimeUnit.SECONDS).restartRequired().size());
        Files.delete(file);
        assertEquals(1, manager.loadAll().get(10, TimeUnit.SECONDS).restartRequired().size());
        assertEquals(List.of("kitchen"), host.activated); assertFalse(host.contexts.get("kitchen").closed);
    }
    @Test void duplicateIdFailsBeforeConstructingProviders() throws Exception {
        Path source = jar("same", "", "", ""); Files.copy(source, source.resolveSibling("duplicate.jar"));
        assertLoadFails("Duplicate module ID"); assertTrue(host.contexts.isEmpty());
    }
    @Test void rewritingAnActiveFileWithAnotherModuleIdStillRequiresRestart() throws Exception {
        Path active = jar("kitchen", "", "", ""); manager.loadAll().get(10, TimeUnit.SECONDS);
        Path replacement = jar("different", "", "", "");
        Files.move(replacement, active, StandardCopyOption.REPLACE_EXISTING);
        var result = manager.loadAll().get(10, TimeUnit.SECONDS);
        assertTrue(result.loaded().isEmpty()); assertEquals(1, result.restartRequired().size());
        assertEquals("kitchen", manager.modules().getFirst().id());
    }
    @Test void failedEnableCleansCandidatesAndPreservesActive() throws Exception {
        jar("kitchen", "", "", ""); manager.loadAll().get(10, TimeUnit.SECONDS);
        jar("failing", "kitchen", "", "public void onEnable(ModuleContext c) { throw new IllegalStateException(\"enable failed\"); }");
        assertLoadFails("enable failed");
        assertTrue(host.contexts.get("failing").closed); assertFalse(host.contexts.get("kitchen").closed);
        assertEquals(1, manager.modules().size()); assertFalse(manager.busy());
    }
    @Test void rejectsCapabilitiesBeforeRunningCandidateCode() throws Exception {
        host.bridge.capabilities = Set.of();
        jar("native", "", "damage_types", "public void onEnable(ModuleContext c) { throw new AssertionError(); }");
        assertLoadFails("unavailable native capabilities"); assertTrue(host.contexts.isEmpty());
    }
    @Test void failedNativeCommitRollsBackWithoutPublishing() throws Exception {
        host.bridge.failCommit = true;
        jar("native", "", "damage_types", "public void declare(ModuleRegistrar r) { r.damageType(new DamageTypeDefinition(\"native:heat\", \"inFire\", 0.1f)); }");
        assertLoadFails("commit failed");
        assertTrue(host.bridge.rolledBack); assertTrue(host.bridge.resumed); assertTrue(manager.modules().isEmpty());
        assertTrue(host.contexts.get("native").closed); assertTrue(host.activated.isEmpty());
    }
    @Test void datapackOnlyModuleWaitsForClientBarrierBeforePreparation() throws Exception {
        host.bridge.capabilities = Set.of("datapacks");
        host.bridge.gate = new CompletableFuture<>();
        jar("data", "", "datapacks", "");
        var loading = manager.loadAll();
        assertTrue(host.bridge.pausedSignal.await(5, TimeUnit.SECONDS));
        assertFalse(loading.isDone());
        assertTrue(host.activated.isEmpty());
        host.bridge.gate.complete(null);
        assertEquals(List.of("data"), loading.get(5, TimeUnit.SECONDS).loaded());
        assertTrue(host.bridge.resumed);
    }
    @Test void concurrentLoadRejectedAndShutdownPreventsDelayedCommit() throws Exception {
        host.bridge.gate = new CompletableFuture<>();
        jar("native", "", "damage_types", "public void declare(ModuleRegistrar r) { r.damageType(new DamageTypeDefinition(\"native:heat\", \"inFire\", 0.1f)); }");
        var loading = manager.loadAll();
        assertThrows(ExecutionException.class, () -> manager.loadAll().get());
        assertTrue(host.bridge.pausedSignal.await(5, TimeUnit.SECONDS));
        manager.close(); host.bridge.gate.complete(null);
        assertThrows(ExecutionException.class, () -> loading.get(5, TimeUnit.SECONDS));
        assertTrue(host.activated.isEmpty()); assertTrue(manager.modules().isEmpty());
    }
    @Test void namespaceEscapeAndPathTraversalAreRejected() throws Exception {
        assertThrows(ExecutionException.class, () -> manager.loadJar("../outside.jar").get());
        jar("native", "", "damage_types", "public void declare(ModuleRegistrar r) { r.damageType(new DamageTypeDefinition(\"other:heat\", \"inFire\", 0.1f)); }");
        assertLoadFails("namespace");
    }
    @Test void permanentRegistryFailurePreventsUnsafeRetryButKeepsExistingModule() throws Exception {
        jar("existing", "", "", ""); manager.loadAll().get(10, TimeUnit.SECONDS);
        jar("gameplay", "", "", "public boolean activationRequiresRestartOnFailure() { return true; } public void onActivate() { throw new IllegalStateException(\"registry activation failed\"); }");
        assertLoadFails("registry activation failed");
        var next = assertThrows(ExecutionException.class, () -> manager.loadAll().get());
        assertTrue(next.getCause().getMessage().contains("restart required"));
        assertEquals("existing", manager.modules().getFirst().id());
        assertFalse(host.contexts.get("existing").closed);
    }
    @Test void failedPermanentRegistryKeepsLazyClassesUntilShutdownOnly() throws Exception {
        jar("kitchen", "", "", "public boolean activationRequiresRestartOnFailure(){return true;}"
                + "public void onActivate(){throw new IllegalStateException(\"test activation\");}"
                + "public static class DefinitionSource {}");
        assertLoadFails("test activation");
        var context = host.contexts.get("kitchen");
        assertTrue(context.closed);
        assertTrue(manager.modules().isEmpty());
        assertNotNull(context.loader.loadClass("fixture.Generated$DefinitionSource"));
        manager.close();
        assertNull(context.loader.getResource("fixture/Generated.class"));
        try (var copies = Files.list(temp.resolve("modules/.loaded"))) {
            assertEquals(0, copies.count());
        }
    }
    private void assertLoadFails(String message) throws Exception {
        var error = assertThrows(ExecutionException.class, () -> manager.loadAll().get(10, TimeUnit.SECONDS));
        assertTrue(error.getCause().getMessage().contains(message), error.toString());
    }
    private Path jar(String id, String depends, String capabilities, String body) throws Exception {
        Path classes = Files.createTempDirectory(temp, "compile-");
        Path source = classes.resolve("Generated.java");
        Files.writeString(source, "package fixture; import net.kaleidoscope.lib.api.*; public final class Generated implements KaleidoscopeModule { " + body + " }");
        Path api = Path.of(KaleidoscopeModule.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-classpath", api.toString(), "-d", classes.toString(), source.toString());
        assertEquals(0, result);
        Path jar = temp.resolve("modules/" + id + ".jar");
        try (JarOutputStream zip = new JarOutputStream(Files.newOutputStream(jar))) {
            try (var files = Files.list(classes.resolve("fixture"))) {
                for (Path file : files.toList()) entry(zip, "fixture/" + file.getFileName(), Files.readAllBytes(file));
            }
            entry(zip, "META-INF/services/net.kaleidoscope.lib.api.KaleidoscopeModule", "fixture.Generated".getBytes(StandardCharsets.UTF_8));
            entry(zip, ModuleDescriptor.FILE, ("id=" + id + "\nversion=1\napi=1\njava=21\ndepends=" + depends + "\ncapabilities=" + capabilities + "\n").getBytes(StandardCharsets.UTF_8));
        }
        return jar;
    }
    private static void entry(JarOutputStream zip, String name, byte[] data) throws IOException { zip.putNextEntry(new JarEntry(name)); zip.write(data); zip.closeEntry(); }
    private static class Host implements ModuleHost {
        final Bridge bridge = new Bridge();
        final Map<String, Context> contexts = new ConcurrentHashMap<>();
        final List<String> activated = new CopyOnWriteArrayList<>();
        public String minecraftVersion() { return "26.2"; }
        public Logger logger() { return Logger.getLogger("ModuleTest"); }
        public NativeBridge nativeBridge() { return bridge; }
        public CompletionStage<Void> global(Runnable action) {
            try { action.run(); return CompletableFuture.completedFuture(null); }
            catch (Throwable e) { return CompletableFuture.failedFuture(e); }
        }
        public ManagedContext context(ModuleDescriptor d, Path path, Map<String, ManagedContext> candidates) {
            Context context = new Context(d.id(), activated); contexts.put(d.id(), context); return context;
        }
    }
    private static class Context implements ModuleHost.ManagedContext {
        final String id; final List<String> activated; boolean closed,activating;int activationEntries;
        Context(String id, List<String> activated) { this.id = id; this.activated = activated; }
        ClassLoader loader;
        public void resources(ClassLoader loader) { this.loader = loader; }
        public ModuleContext api() { return null; }
        public void activate() { activated.add(id); }
        public void beginActivation(){activating=true;activationEntries++;}
        public void endActivation(){activating=false;}
        public void close() { closed = true; }
    }
    private static class Bridge implements NativeBridge {
        Set<String> capabilities = Set.of("damage_types"); boolean failCommit, rolledBack, resumed; volatile boolean paused;
        CompletableFuture<Void> gate = CompletableFuture.completedFuture(null);
        final CountDownLatch pausedSignal = new CountDownLatch(1);
        public String version() { return "26.2"; }
        public Set<String> capabilities() { return capabilities; }
        public PreparedMutation prepare(List<DamageTypeDefinition> values) { return new PreparedMutation() {
            public void commit() { if (failCommit) throw new IllegalStateException("commit failed"); }
            public void rollback() { rolledBack = true; }
        }; }
        public CompletionStage<Void> pauseClients() { paused = true; pausedSignal.countDown(); return gate; }
        public void resumeClients() { resumed = true; }
        public void close() { }
    }
}
