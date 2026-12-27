package net.kaleidoscope.lib.bukkit;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.*;
import org.bukkit.plugin.java.JavaPlugin;

/** One shared runtime class identity for every gameplay module. */
final class ContentRuntime implements AutoCloseable {
    private ClassLoader parent;
    private URLClassLoader runtime;
    synchronized ClassLoader parent(JavaPlugin host) {
        if (parent != null) return parent;
        ClassLoader providers = new ClassLoader(host.getClass().getClassLoader()) {
            @Override public java.net.URL getResource(String name) {
                if(name.startsWith("net/momirealms/craftengine/")||name.startsWith("net/momirealms/sparrow/")) {
                    var plugin=host.getServer().getPluginManager().getPlugin("CraftEngine");
                    if(plugin!=null) {
                        var resource=plugin.getClass().getClassLoader().getResource(name);
                        if(resource!=null)return resource;
                    }
                }
                return super.getResource(name);
            }
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                String source = name.startsWith("net.momirealms.craftengine.") || name.startsWith("net.momirealms.sparrow.") ? "CraftEngine"
                        : name.startsWith("me.clip.placeholderapi.") ? "PlaceholderAPI" : null;
                if (source != null) {
                    var plugin = host.getServer().getPluginManager().getPlugin(source);
                    if (plugin != null && plugin.isEnabled()) return plugin.getClass().getClassLoader().loadClass(name);
                }
                return super.loadClass(name, resolve);
            }
        };
        if (PlayerPacketAdapters.revision(host.getServer().getMinecraftVersion())==null) return parent = providers;
        try {
            Path target = host.getDataFolder().toPath().resolve(".cache/content-runtime.jar");
            Files.createDirectories(target.getParent());
            try (var input = host.getResource("adapters/runtime/kaleidoscope-content-runtime-" + host.getDescription().getVersion() + ".jar")) {
                if (input == null) throw new IOException("Shared gameplay runtime is missing");
                Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
            }
            runtime = new URLClassLoader(new java.net.URL[]{target.toUri().toURL()}, providers);
            return parent = runtime;
        } catch (IOException failure) { throw new IllegalStateException("Cannot load shared gameplay runtime", failure); }
    }
    @Override public void close() {
        try { if (runtime != null) runtime.close(); }
        catch (IOException ignored) { }
        runtime = null; parent = null;
    }
}
