package net.kaleidoscope.lib.bukkit.craftengine;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;
import java.util.regex.Pattern;
import net.kaleidoscope.lib.api.craftengine.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Select a separately compiled adapter. CE method calls live in that adapter, never reflection. */
public final class CraftEngineBridges implements AutoCloseable {
    private final List<URLClassLoader> loaders = new ArrayList<>();
    public CraftEngineBridge load(Plugin host) {
        Plugin ce = host.getServer().getPluginManager().getPlugin("CraftEngine");
        if (ce == null || !ce.isEnabled()) return unavailable("absent");
        String version = ce.getDescription().getVersion();
        int series = supportedSeries(version);
        if (series < 0) return unavailable(version + " (unsupported)");
        String name = "kaleidoscope-ce-v26_" + series + "-" + host.getDescription().getVersion() + ".jar";
        URLClassLoader loader = null;
        try {
            Path target = host.getDataFolder().toPath().resolve(".cache/ce").resolve(name);
            Files.createDirectories(target.getParent());
            try (var input = host.getResource("adapters/ce/" + name)) {
                if (input == null) throw new IOException("Missing packaged CraftEngine adapter: " + name);
                Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
            }
            ClassLoader shared = new ClassLoader(CraftEngineBridge.class.getClassLoader()) {
                @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                    if (name.startsWith("net.momirealms.craftengine.")) return ce.getClass().getClassLoader().loadClass(name);
                    return super.loadClass(name, resolve);
                }
            };
            loader = new URLClassLoader(new java.net.URL[]{target.toUri().toURL()}, shared);
            URLClassLoader selectedLoader = loader;
            var providers = ServiceLoader.load(CraftEngineAdapterFactory.class, loader).stream()
                    .filter(p -> p.type().getClassLoader() == selectedLoader).toList();
            if (providers.size() != 1) throw new IllegalStateException("Expected one CraftEngine adapter factory");
            CraftEngineBridge bridge = providers.getFirst().get().create(host, ce);
            loaders.add(loader);
            return bridge;
        } catch (IOException | LinkageError | RuntimeException | ServiceConfigurationError error) {
            if (loader != null) try { loader.close(); } catch (IOException cleanup) { error.addSuppressed(cleanup); }
            host.getLogger().log(Level.WARNING, "Cannot load the compiled CraftEngine " + version + " adapter", error);
            return unavailable(version + " (adapter unavailable)");
        }
    }
    public static int supportedSeries(String version) {
        var matcher = Pattern.compile("^26\\.(5|6|7|8|9|10|11|12)(?:\\.\\d+)*(?:[-+].*)?$").matcher(version);
        if (!matcher.matches()) return -1;
        int series = Integer.parseInt(matcher.group(1));
        if (series == 8) {
            String[] parts = version.split("[-+]", 2)[0].split("\\.");
            if (parts.length < 3 || Integer.parseInt(parts[2]) < 2) return -1;
        }
        return series;
    }
    public static CraftEngineBridge unavailable(String version) {
        return new CraftEngineBridge() {
            public boolean available() { return false; }
            public boolean ready() { return false; }
            public String version() { return version; }
            public Set<Capability> capabilities() { return Set.of(); }
            public Optional<ItemStack> createItem(String id) { throw unsupported(); }
            public Optional<String> itemId(ItemStack item) { throw unsupported(); }
            public Set<String> itemIds() { throw unsupported(); }
            public AutoCloseable onReload(Runnable callback) { throw unsupported(); }
            private UnsupportedOperationException unsupported() { return new UnsupportedOperationException("CraftEngine bridge unavailable: " + version); }
        };
    }
    @Override public void close() {
        for (URLClassLoader loader : loaders) try { loader.close(); } catch (IOException ignored) { }
        loaders.clear();
    }
}
