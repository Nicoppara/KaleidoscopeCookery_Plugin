package net.kaleidoscope.lib.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;

public record ModuleDescriptor(String id, String version, Set<String> dependencies, Set<String> capabilities, Set<String> craftEngineCapabilities,
                               int javaVersion, String minMinecraft, String maxMinecraft, String nativeNamespace) {
    public ModuleDescriptor(String id, String version, Set<String> dependencies, Set<String> capabilities, Set<String> craftEngineCapabilities,
                            int javaVersion, String minMinecraft, String maxMinecraft) {
        this(id, version, dependencies, capabilities, craftEngineCapabilities, javaVersion, minMinecraft, maxMinecraft, id);
    }
    public static final String FILE = "kaleidoscope-module.properties";
    public static ModuleDescriptor read(Path jar) throws IOException {
        Properties p = new Properties();
        try (JarFile file = new JarFile(jar.toFile())) {
            var entry = file.getJarEntry(FILE);
            if (entry == null) throw new IllegalArgumentException(jar.getFileName() + " is not a Kaleidoscope module: missing " + FILE);
            try (var input = file.getInputStream(entry)) { p.load(input); }
        }
        String id = required(p, "id");
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,63}")) throw new IllegalArgumentException("Invalid module ID: " + id);
        if (!required(p, "api").equals("1")) throw new IllegalArgumentException(id + ": unsupported Lib API");
        String version = required(p, "version");
        String namespace = p.getProperty("namespace", id);
        if (!namespace.matches("[a-z0-9_.-]+") || namespace.equals("minecraft")) throw new IllegalArgumentException("Invalid native namespace: " + namespace);
        int java = Integer.parseInt(p.getProperty("java", "21"));
        String min = p.getProperty("minecraft.min", "1.21.2");
        String max = p.getProperty("minecraft.max", "26.4.1");
        compareVersions(min, max);
        if (compareVersions(min, max) > 0) throw new IllegalArgumentException(id + ": invalid Minecraft range");
        Set<String> dependencies = csv(p.getProperty("depends", ""));
        for (String dependency : dependencies) if (!dependency.matches("[a-z0-9][a-z0-9_-]{0,63}"))
            throw new IllegalArgumentException(id + ": invalid dependency " + dependency);
        return new ModuleDescriptor(id, version, dependencies, csv(p.getProperty("capabilities", "")),
                csv(p.getProperty("requires.craftengine", "")), java, min, max, namespace);
    }
    public void validateEnvironment(String minecraft, int java, Set<String> available) {
        if (javaVersion > java || javaVersion < 21) throw new IllegalArgumentException(id + ": requires Java " + javaVersion);
        if (compareVersions(minecraft, minMinecraft) < 0 || compareSeries(minecraft, maxMinecraft) > 0)
            throw new IllegalArgumentException(id + ": unsupported Minecraft " + minecraft);
        if (!available.containsAll(capabilities)) throw new IllegalArgumentException(id + ": unavailable native capabilities " + capabilities);
    }
    private static String required(Properties p, String key) {
        String value = p.getProperty(key, "").trim();
        if (value.isEmpty()) throw new IllegalArgumentException("Missing module property: " + key);
        return value;
    }
    private static Set<String> csv(String text) {
        Set<String> values = new LinkedHashSet<>();
        for (String part : text.split(",")) if (!part.isBlank()) values.add(part.trim());
        return Collections.unmodifiableSet(values);
    }
    private static int[] parts(String value) {
        if (!value.matches("[0-9]+(?:\\.[0-9]+){1,2}")) throw new IllegalArgumentException("Invalid Minecraft version: " + value);
        return Arrays.stream(value.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }
    public static int compareVersions(String a, String b) {
        int[] left = parts(a), right = parts(b);
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int result = Integer.compare(i < left.length ? left[i] : 0, i < right.length ? right[i] : 0);
            if (result != 0) return result;
        }
        return 0;
    }
    private static int compareSeries(String value, String bound) {
        int[] a = parts(value), b = parts(bound);
        for (int i = 0; i < b.length; i++) {
            int result = Integer.compare(i < a.length ? a[i] : 0, b[i]);
            if (result != 0) return result;
        }
        return 0;
    }
}
