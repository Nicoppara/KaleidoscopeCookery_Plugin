package net.kaleidoscope.lib.bukkit;

import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import org.bukkit.plugin.java.JavaPlugin;

final class NativeAdapters implements AutoCloseable {
    private URLClassLoader loader;
    private NativeBridge bridge;
    NativeBridge load(JavaPlugin plugin) {
        String version = plugin.getServer().getMinecraftVersion();
        bridge = unavailable(version);
        String suffix = switch (version) {
            case "26.2" -> "26_2";
            case "26.3" -> "26_3";
            case "26.4", "26.4.1" -> "26_4";
            default -> null;
        };
        if (suffix == null) return bridge;
        try {
            Path path = plugin.getDataFolder().toPath().resolve(".cache/kaleidoscope-nms-v" + suffix + ".jar");
            Files.createDirectories(path.getParent());
            try (var stream = plugin.getResource("adapters/kaleidoscope-nms-v" + suffix + "-" + plugin.getDescription().getVersion() + ".jar")) {
                if (stream == null) throw new IllegalStateException(version + " adapter is missing from plugin JAR");
                Files.copy(stream, path, StandardCopyOption.REPLACE_EXISTING);
            }
            loader = new URLClassLoader(new java.net.URL[]{path.toUri().toURL()}, NativeBridge.class.getClassLoader());
            bridge = (NativeBridge) Class.forName("net.kaleidoscope.lib.nms.v" + suffix + ".NativeBridge" + suffix.replace("_", ""), true, loader)
                    .getConstructor(JavaPlugin.class).newInstance(plugin);
        } catch (ReflectiveOperationException | java.io.IOException | LinkageError | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, version + " native adapter unavailable; ordinary modules remain available", e);
            close(); bridge = unavailable(version);
        }
        return bridge;
    }
    private static NativeBridge unavailable(String version) {
        return new NativeBridge() {
            public String version() { return version + " (native capabilities unavailable)"; }
            public Set<String> capabilities() { return Set.of(); }
            public PreparedMutation prepare(List<DamageTypeDefinition> additions) {
                if (!additions.isEmpty()) throw new UnsupportedOperationException("Native hot loading unavailable on " + version);
                return new PreparedMutation() { public void commit() { } public void rollback() { } };
            }
            public CompletionStage<Void> pauseClients() { return CompletableFuture.failedFuture(new UnsupportedOperationException("No native client sync")); }
            public void resumeClients() { }
            public void close() { }
        };
    }
    @Override public void close() {
        try { if (bridge != null) bridge.close(); }
        finally { bridge=null;try { if (loader != null) loader.close(); } catch (java.io.IOException ignored) { } finally { loader=null; } }
    }
}
