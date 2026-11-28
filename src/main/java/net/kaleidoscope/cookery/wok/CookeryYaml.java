package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.libraries.yaml.SparrowYaml;
import net.momirealms.craftengine.libraries.yaml.YamlDocument;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

final class CookeryYaml {
    private static final SparrowYaml YAML = SparrowYaml.create();

    private CookeryYaml() {}

    static YamlDocument load(Path path) {
        try {
            return YAML.load(path);
        } catch (IOException | RuntimeException error) {
            throw new IllegalArgumentException("Cannot load " + path, error);
        }
    }

    static YamlDocument resource(String name) {
        try {
            return YAML.loadFromResource(CookeryYaml.class.getClassLoader(), name);
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot load bundled " + name, error);
        }
    }

    // 启动时补齐缺项，保留磁盘上的配置内容和注释
    static SectionNode withDefaults(SectionNode config, SectionNode defaults) {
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

    static Map<String, String> messages(SectionNode source) {
        var result = new HashMap<String, String>();
        source.value().forEach((key, node) -> {
            if (node.isScalar() && node.value() != null) {
                result.put(key.toString(), node.value().toString());
            }
        });
        return result;
    }
}
