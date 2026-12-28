package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Parsed at activation and on explicit settings reload. CE remains the owner of durations. */
final class EffectPolicy {
    record Rule(boolean enabled, double chance, int level) {
        static final Rule DEFAULT = new Rule(true, 1, 0);

        boolean accepts() {
            return enabled && (chance >= 1 || chance > 0 && ThreadLocalRandom.current().nextDouble() < chance);
        }

        int amplifier(int original) {
            return level == 0 ? original : level - 1;
        }
    }

    private EffectPolicy() {}

    static double limit(org.bukkit.configuration.ConfigurationSection config, String id,
                        String field, double fallback, double min, double max) {
        String path = "effects." + id + "." + field;
        if (!config.contains(path)) return fallback;
        if (config.get(path) instanceof Number number) {
            double value = number.doubleValue();
            if (value >= min && value <= max) return value;
        }
        throw new IllegalArgumentException("effects.yml " + path + " must be within [" + min + ", " + max + "]");
    }

    static YamlConfiguration load(EffectModule plugin) {
        var file = new File(plugin.getDataFolder(), "effects.yml");
        var yaml = new YamlConfiguration();
        try {
            if (!file.exists()) {
                // A previous module jar may not yet ship the settings resource.
                try (var resource = plugin.getResource("effects.yml")) {
                    if (resource == null) return yaml;
                }
                plugin.saveResource("effects.yml", false);
            }
            yaml.load(file);
            return yaml;
        } catch (IOException | InvalidConfigurationException error) {
            throw new IllegalArgumentException("Cannot read " + file, error);
        }
    }

    static Map<String, Rule> rules(YamlConfiguration yaml, Set<String> ids, boolean hostEnabled) {
        var rules = new HashMap<String, Rule>();
        boolean global = hostEnabled && yaml.getBoolean("enabled", true);
        for (String id : ids) {
            String path = "effects." + id + ".";
            var chance = yaml.get(path + "chance", 1.0);
            var level = yaml.get(path + "level", 0);
            if (!(chance instanceof Number probability) || !(probability.doubleValue() >= 0 && probability.doubleValue() <= 1)
                    || !(level instanceof Integer value) || value < 0 || value > 256
                    || !(yaml.get(path + "enabled", true) instanceof Boolean enabled)
                    || !(yaml.get("enabled", true) instanceof Boolean)) {
                throw new IllegalArgumentException("Invalid effects.yml settings for " + id + " (enabled, chance or level)");
            }
            rules.put(id, new Rule(global && enabled, probability.doubleValue(), value));
        }
        return Map.copyOf(rules);
    }
}
