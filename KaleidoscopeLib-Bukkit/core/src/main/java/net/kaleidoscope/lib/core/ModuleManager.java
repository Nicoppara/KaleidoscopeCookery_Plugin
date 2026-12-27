package net.kaleidoscope.lib.core;

import net.kaleidoscope.lib.api.*;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
import java.util.logging.Level;

/** Append-only manager. One batch owns preparation, publication, and cleanup until it completes. */
public final class ModuleManager implements AutoCloseable {
    public record ModuleInfo(String id, String version, String jar) { }
    public record LoadReport(List<String> loaded, List<String> restartRequired) { }
    private final Path directory;
    private final ModuleHost host;
    private final ExecutorService io = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("Kaleidoscope-module-io").daemon(true).factory());
    private final AtomicBoolean busy = new AtomicBoolean();
    private final Map<String, Loaded> active = new LinkedHashMap<>();
    private volatile List<ModuleInfo> published = List.of();
    private volatile boolean closed;
    private volatile boolean recoveryRequired;
    private Batch pending;
    // CE keeps permanent registry entries even after a failed activation. Their callbacks
    // may resolve nested classes during the first resource scan or a later reload.
    private final List<Loaded> retainedLoaders = new ArrayList<>();

    public ModuleManager(Path directory, ModuleHost host) throws IOException {
        this.directory = directory.toAbsolutePath().normalize(); this.host = host;
        Files.createDirectories(this.directory.resolve(".loaded"));
    }
    public List<ModuleInfo> modules() { return published; }
    public boolean busy() { return busy.get(); }
    public record ReloadReport(List<String> updated, List<String> failed) {}

    /** Called on the global scheduler, serialized with module loading. */
    public ReloadReport reloadConfig(String target) {
        if (closed || !busy.compareAndSet(false, true)) throw new IllegalStateException("模块管理器忙，请稍后再试");
        try {
            List<Loaded> selected;
            synchronized (active) {
                selected = active.values().stream().filter(m -> "all".equalsIgnoreCase(target)
                        || m.descriptor.id().equalsIgnoreCase(target)).toList();
            }
            if (selected.isEmpty()) throw new IllegalArgumentException("没有匹配的已加载模块 " + target);
            List<String> updated = new ArrayList<>(), failed = new ArrayList<>();
            for (var entry : selected) {
                String id = entry.descriptor.id();
                try {
                    entry.module.onReloadConfig();
                    updated.add(id);
                } catch (RuntimeException | LinkageError error) {
                    host.logger().log(Level.WARNING, "Cannot reload settings for " + id, error);
                    failed.add(id + " (" + error.getMessage() + ")");
                }
            }
            return new ReloadReport(List.copyOf(updated), List.copyOf(failed));
        } finally {
            busy.set(false);
        }
    }

    public CompletableFuture<LoadReport> loadAll() { return load(null); }
    /** Called only by the host's onEnable, before CE starts parsing third-party content. */
    public CompletableFuture<LoadReport> loadStartup() {
        if(closed||!busy.compareAndSet(false,true))return CompletableFuture.failedFuture(new IllegalStateException("Module manager unavailable during startup"));
        var result=new CompletableFuture<LoadReport>();
        try { begin(discover(null),result); }
        catch(Throwable failure){busy.set(false);result.completeExceptionally(cause(failure));}
        return result;
    }
    public CompletableFuture<LoadReport> loadJar(String name) {
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".jar") || !Path.of(name).getFileName().toString().equals(name))
            return CompletableFuture.failedFuture(new IllegalArgumentException("Use a JAR filename inside modules/"));
        return load(name);
    }
    private CompletableFuture<LoadReport> load(String name) {
        if (closed) return CompletableFuture.failedFuture(new IllegalStateException("Module manager is closed"));
        if (recoveryRequired) return CompletableFuture.failedFuture(new IllegalStateException("A previous irreversible registration failed; restart required before loading more modules"));
        if (!busy.compareAndSet(false, true)) return CompletableFuture.failedFuture(new IllegalStateException("A module load is already running"));
        CompletableFuture<LoadReport> result = new CompletableFuture<>();
        try {
            CompletableFuture.supplyAsync(() -> {
                try { return discover(name); } catch (Exception e) { throw new CompletionException(e); }
            }, io).whenComplete((batch, error) -> {
                if (error != null) { busy.set(false); result.completeExceptionally(cause(error)); return; }
                host.global(() -> begin(batch, result)).whenComplete((ignored, schedulingError) -> {
                    if (schedulingError != null) { batch.close(); busy.set(false); result.completeExceptionally(cause(schedulingError)); }
                });
            });
        } catch (RejectedExecutionException e) { busy.set(false); result.completeExceptionally(e); }
        return result;
    }
    private Batch discover(String name) throws Exception {
        Map<String, Loaded> running;
        synchronized (active) { running = Map.copyOf(active); }
        List<Path> jars;
        if (name == null) {
            try (var files = Files.list(directory)) {
                jars = files.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                        .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")).sorted().toList();
            }
        } else {
            Path path = directory.resolve(name).normalize();
            if (!path.getParent().equals(directory) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                throw new IllegalArgumentException("Module JAR not found: " + name);
            jars = List.of(path);
        }
        Batch batch = new Batch();
        try {
            Map<String, Loaded> additions = new LinkedHashMap<>();
            Map<String, String> seen = new HashMap<>();
            for (Path jar : jars) {
                // All subsequent inspection and loading uses one immutable private copy.
                Path copy = Files.createTempFile(directory.resolve(".loaded"), "module-", ".jar");
                Loaded loaded = new Loaded(jar, copy); batch.loaded.add(loaded);
                Files.copy(jar, copy, StandardCopyOption.REPLACE_EXISTING);
                loaded.hash = digest(copy);
                Loaded samePath = running.values().stream().filter(l -> l.source.equals(jar)).findFirst().orElse(null);
                if (samePath != null) {
                    String id = samePath.descriptor.id();
                    if (seen.putIfAbsent(id, jar.getFileName().toString()) != null)
                        throw new IllegalArgumentException("Duplicate module ID: " + id);
                    if (!samePath.hash.equals(loaded.hash)) batch.restart.add(id + " (changed JAR)");
                    loaded.close(); continue;
                }
                loaded.descriptor = ModuleDescriptor.read(copy);
                var d = loaded.descriptor;
                if (seen.putIfAbsent(d.id(), jar.getFileName().toString()) != null)
                    throw new IllegalArgumentException("Duplicate module ID: " + d.id());
                Loaded previous = running.get(d.id());
                if (previous != null) {
                    if (!previous.hash.equals(loaded.hash)) batch.restart.add(d.id() + " (changed JAR)");
                    loaded.close(); continue;
                }
                d.validateEnvironment(host.minecraftVersion(), Runtime.version().feature(), host.nativeBridge().capabilities());
                if (!host.craftEngineCapabilities().containsAll(d.craftEngineCapabilities()))
                    throw new IllegalArgumentException(d.id() + ": unavailable CraftEngine capabilities " + d.craftEngineCapabilities());
                try (JarFile contents = new JarFile(copy.toFile())) {
                    if (contents.stream().anyMatch(e -> e.getName().startsWith("net/kaleidoscope/lib/api/") && e.getName().endsWith(".class")))
                        throw new IllegalArgumentException(d.id() + ": module must not bundle the Lib API");
                }
                additions.put(d.id(), loaded);
            }
            if (name == null) for (Loaded loaded : running.values()) if (!Files.exists(loaded.source))
                batch.restart.add(loaded.descriptor.id() + " (missing JAR; still running)");
            batch.ordered.addAll(order(additions, running.keySet()));
            return batch;
        } catch (Throwable error) { batch.close(); throw error; }
    }
    private static List<Loaded> order(Map<String, Loaded> additions, Set<String> running) {
        List<Loaded> result = new ArrayList<>(); Set<String> visiting = new HashSet<>(), done = new HashSet<>(running);
        for (String id : new TreeSet<>(additions.keySet())) visit(id, additions, visiting, done, result);
        return result;
    }
    private static void visit(String id, Map<String, Loaded> additions, Set<String> visiting, Set<String> done, List<Loaded> result) {
        if (done.contains(id)) return;
        if (!visiting.add(id)) throw new IllegalArgumentException("Cyclic module dependency: " + id);
        Loaded next = additions.get(id);
        if (next == null) throw new IllegalArgumentException("Missing module dependency: " + id);
        for (String dependency : new TreeSet<>(next.descriptor.dependencies())) visit(dependency, additions, visiting, done, result);
        visiting.remove(id); done.add(id); result.add(next);
    }
    private void begin(Batch batch, CompletableFuture<LoadReport> result) {
        pending = batch;
        try {
            requireOpen();
            Map<String, ModuleHost.ManagedContext> contexts = new LinkedHashMap<>();
            Map<String, ClassLoader> loaders = new LinkedHashMap<>();
            synchronized (active) { active.forEach((id, module) -> loaders.put(id, module.loader)); }
            List<DamageTypeDefinition> damage = new ArrayList<>(); Set<String> keys = new HashSet<>();
            for (Loaded loaded : batch.ordered) {
                loaded.loader = new ModuleClassLoader(loaded.copy.toUri().toURL(), host.moduleParent(),
                        loaded.descriptor.dependencies().stream().sorted().map(loaders::get).toList());
                loaders.put(loaded.descriptor.id(), loaded.loader);
                var providers = ServiceLoader.load(KaleidoscopeModule.class, loaded.loader).stream()
                        .filter(p -> p.type().getClassLoader() == loaded.loader).toList();
                if (providers.size() != 1) throw new IllegalArgumentException(loaded.descriptor.id() + ": expected exactly one module provider");
                loaded.module = providers.getFirst().get();
                boolean[] declaring = {true};
                Thread declaringThread = Thread.currentThread();
                try {
                    loaded.module.declare(definition -> {
                        if (!declaring[0] || Thread.currentThread() != declaringThread) throw new IllegalStateException("Registration is only allowed synchronously in declare()");
                        if (!loaded.descriptor.capabilities().contains("damage_types")) throw new IllegalArgumentException("Declare damage_types in module capabilities");
                        if (!definition.key().startsWith(loaded.descriptor.nativeNamespace() + ":")) throw new IllegalArgumentException("Damage key must belong to module namespace");
                        if (!keys.add(definition.key())) throw new IllegalArgumentException("Duplicate damage key: " + definition.key());
                        damage.add(definition);
                    });
                } finally { declaring[0] = false; }
                loaded.context = host.context(loaded.descriptor, directory.resolve(loaded.descriptor.id()), contexts);
                loaded.context.resources(loaded.loader);
                contexts.put(loaded.descriptor.id(), loaded.context);
                loaded.enabling = true;
                loaded.module.onEnable(loaded.context.api());
            }
            batch.nativeMutation = host.nativeBridge().prepare(List.copyOf(damage));
            boolean needsSync = !damage.isEmpty() || batch.ordered.stream().anyMatch(loaded ->
                    loaded.descriptor.capabilities().contains("datapacks") || loaded.descriptor.capabilities().contains("native_resources") || loaded.descriptor.capabilities().contains("client_registry_sync"));
            if (!needsSync) finish(batch, result, null);
            else host.nativeBridge().pauseClients().whenComplete((ignored, error) -> {
                host.global(() -> finish(batch, result, error)).whenComplete((unused, schedulingError) -> {
                    if (schedulingError != null) {
                        batch.close(); host.nativeBridge().resumeClients(); busy.set(false);
                        result.completeExceptionally(cause(schedulingError));
                    }
                });
            });
        } catch (Throwable error) { finish(batch, result, error); }
    }
    private void finish(Batch batch, CompletableFuture<LoadReport> result, Throwable failure) {
        if (failure == null && !batch.prepared) {
            try {
                requireOpen();
                if (batch.nativeMutation != null) batch.nativeMutation.commit();
                batch.prepared = true;
                CompletionStage<Void> preparation = CompletableFuture.completedFuture(null);
                for (Loaded loaded : batch.ordered) {
                    if (loaded.module.activationRequiresRestartOnFailure()) batch.requiresRestartOnFailure = true;
                    preparation = preparation.thenCompose(ignored -> {
                        CompletableFuture<Void> step = new CompletableFuture<>();
                        host.global(() -> {
                            try { requireOpen(); Objects.requireNonNull(loaded.module.onPrepare()).whenComplete((value,error) -> {
                                if(error == null)step.complete(null);else step.completeExceptionally(error);
                            }); }
                            catch(Throwable error){step.completeExceptionally(error);}
                        }).whenComplete((value,error)->{if(error!=null)step.completeExceptionally(error);});
                        return step;
                    });
                }
                preparation.whenComplete((ignored, error) -> host.global(() -> finish(batch, result, error))
                        .whenComplete((unused, schedulingError) -> {
                            if (schedulingError != null) {
                                batch.close(); host.nativeBridge().resumeClients(); busy.set(false);
                                result.completeExceptionally(cause(schedulingError));
                            }
                        }));
                return;
            } catch (Throwable error) { failure = error; }
        }
        try {
            requireOpen();
            if (failure != null) throw cause(failure);
            for (Loaded loaded : batch.ordered) {
                if (loaded.module.activationRequiresRestartOnFailure()) batch.requiresRestartOnFailure = true;
                loaded.context.beginActivation();
                try { loaded.module.onActivate(); } finally { loaded.context.endActivation(); }
            }
            for (Loaded loaded : batch.ordered) loaded.context.activate();
            synchronized (active) {
                for (Loaded loaded : batch.ordered) active.put(loaded.descriptor.id(), loaded);
                published = active.values().stream().map(l -> new ModuleInfo(l.descriptor.id(), l.descriptor.version(), l.source.getFileName().toString())).toList();
            }
            batch.committed = true;
            for (Loaded loaded : batch.ordered) try { loaded.context.startTasks(); }
            catch (Throwable error) { host.logger().log(Level.SEVERE, loaded.descriptor.id() + ": module is enabled but task startup failed", error); }
            host.nativeBridge().resumeClients(); pending = null; busy.set(false);
            result.complete(new LoadReport(batch.ordered.stream().map(l -> l.descriptor.id()).toList(), List.copyOf(batch.restart)));
        } catch (Throwable error) {
            if (batch.requiresRestartOnFailure) {
                recoveryRequired = true;
                synchronized (retainedLoaders) {
                    if (!closed) {
                        for (Loaded loaded : batch.ordered) {
                            loaded.retainLoader = true;
                            retainedLoaders.add(loaded);
                        }
                    }
                }
                host.logger().log(Level.SEVERE, "Gameplay registry activation failed. Existing modules remain running; restart before retrying this load.", error);
            }
            if (batch.nativeMutation != null) try { batch.nativeMutation.rollback(); }
            catch (Throwable rollback) { recoveryRequired = true; error.addSuppressed(rollback); host.logger().log(Level.SEVERE, "Native rollback failed; restart required", rollback); }
            batch.close(); host.nativeBridge().resumeClients(); pending = null; busy.set(false);
            result.completeExceptionally(error);
        }
    }
    private void requireOpen() { if (closed) throw new IllegalStateException("Module manager is closed"); }
    private static Throwable cause(Throwable error) {
        while ((error instanceof CompletionException || error instanceof ExecutionException) && error.getCause() != null) error = error.getCause();
        return error;
    }
    private static String digest(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) { byte[] buffer = new byte[8192]; int n; while ((n = input.read(buffer)) > 0) digest.update(buffer, 0, n); }
        return HexFormat.of().formatHex(digest.digest());
    }
    @Override public void close() {
        closed = true; io.shutdownNow();
        if (pending != null) pending.close();
        List<Loaded> loaded;
        synchronized (active) { loaded = new ArrayList<>(active.values()); active.clear(); published = List.of(); }
        Collections.reverse(loaded); loaded.forEach(Loaded::close);
        List<Loaded> retained;
        synchronized (retainedLoaders) {
            retained = List.copyOf(retainedLoaders);
            retainedLoaders.clear();
        }
        for (Loaded failed : retained.reversed()) {
            failed.close();
            failed.releaseLoader();
        }
        host.nativeBridge().resumeClients();
    }
    private final class Batch implements AutoCloseable {
        final List<Loaded> loaded = new ArrayList<>(), ordered = new ArrayList<>();
        final List<String> restart = new ArrayList<>();
        NativeBridge.PreparedMutation nativeMutation;
        boolean committed;
        boolean prepared;
        boolean requiresRestartOnFailure;
        @Override public void close() {
            if (committed) return;
            List<Loaded> reverse = new ArrayList<>(ordered); Collections.reverse(reverse); reverse.forEach(Loaded::close);
            loaded.forEach(Loaded::close);
        }
    }
    private final class Loaded implements AutoCloseable {
        final Path source, copy;
        ModuleDescriptor descriptor;
        String hash;
        URLClassLoader loader;
        KaleidoscopeModule module;
        ModuleHost.ManagedContext context;
        boolean enabling, disposed;
        volatile boolean retainLoader;
        Loaded(Path source, Path copy) { this.source = source; this.copy = copy; }
        @Override public synchronized void close() {
            if (disposed) return; disposed = true;
            if (context != null) context.deactivate();
            try { if (enabling) module.onDisable(); } catch (Throwable e) { host.logger().log(Level.WARNING, "Module shutdown callback failed", e); }
            try { if (context != null) context.close(); } catch (Throwable e) { host.logger().log(Level.WARNING, "Module resources failed to close", e); }
            if (!retainLoader) releaseLoader();
        }
        private synchronized void releaseLoader() {
            try { if (loader != null) loader.close(); Files.deleteIfExists(copy); }
            catch (IOException e) { host.logger().log(Level.WARNING, "Cannot remove cached module " + copy, e); }
        }
    }
}
