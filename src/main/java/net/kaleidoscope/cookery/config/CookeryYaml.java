package net.kaleidoscope.cookery.config;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.SparrowYaml;
import net.momirealms.craftengine.libraries.yaml.YamlDocument;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class CookeryYaml {
    private static final SparrowYaml YAML = SparrowYaml.create();

    private CookeryYaml() {}

    public static YamlDocument load(Path path) {
        try {
            return YAML.load(path);
        } catch (IOException | RuntimeException error) {
            throw new IllegalArgumentException("Cannot load " + path, error);
        }
    }

    public static YamlDocument resource(String name) {
        try {
            return YAML.loadFromResource(CookeryYaml.class.getClassLoader(), name);
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot load bundled " + name, error);
        }
    }

    // 启动时补齐缺项，保留磁盘上的配置内容和注释
    public static SectionNode withDefaults(SectionNode config, SectionNode defaults) {
        for (var entry : defaults.value().entrySet()) {
            var current = config.value().get(entry.getKey());
            var fallback = entry.getValue();
            if (current == null || current.value() == null) {
                config.setSubNode(entry.getKey(), fallback.representValue());
            } else if (current instanceof SectionNode section && fallback instanceof SectionNode defaultSection) {
                withDefaults(section, defaultSection);
            }
        }
        return config;
    }

    public static void appendMobReference(JavaPlugin plugin, Path path) throws IOException {
        String header = "# Paper 26.3 原版生物对照表（仅供查阅，按成年体）";
        if (Files.readString(path).contains(header)) return;
        try (var input = plugin.getResource("config.yml")) {
            String resource = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            int start = resource.indexOf(header);
            if (start >= 0) Files.writeString(path, "\n" + resource.substring(start), StandardOpenOption.APPEND);
        }
    }

    public static Map<String, String> messages(SectionNode source) {
        var result = new HashMap<String, String>();
        source.value().forEach((key, node) -> {
            if (node.isScalar() && node.value() != null) {
                result.put(key.toString(), node.value().toString());
            }
        });
        return result;
    }

    public static YamlDocument loadSetting(JavaPlugin plugin, String name) {
        Path path = plugin.getDataFolder().toPath().resolve(name);
        if (Files.notExists(path)) {
            plugin.saveResource(name, false);
        }
        return load(path);
    }

    public static SectionNode section(SectionNode parent, String key) {
        var section = parent.getSectionOrNull(Route.from(key));
        if (section == null) {
            throw new IllegalArgumentException("Missing mapping " + parent.route().add(key));
        }
        return section;
    }

    public static int integer(SectionNode config, String key, int minimum, int maximum) {
        if (!(config.getValue(Route.from(key)) instanceof Integer value) || value < minimum || value > maximum) {
            throw new IllegalArgumentException(config.route().add(key) + " must be an integer between " + minimum + " and " + maximum);
        }
        return value;
    }

    public static Key key(String raw) {
        if (raw == null || !raw.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) {
            throw new IllegalArgumentException("Invalid item ID " + raw);
        }
        return Key.of(raw);
    }
}
