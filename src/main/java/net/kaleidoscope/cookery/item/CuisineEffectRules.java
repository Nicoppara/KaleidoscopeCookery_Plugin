package net.kaleidoscope.cookery.item;

import com.google.gson.JsonParser;
import net.kaleidoscope.cookery.api.ItemTags;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

final class CuisineEffectRules {
    static final String FILE = "cuisine-effects.yml";
    private static final Set<String> EFFECTS = Set.of(
            "flatulence", "tundra_strider", "warmth", "satiated_shield", "vigor", "sulfur",
            "mustard", "preservation", "hinder", "projectile_dodge", "instant_smelting", "vitality");
    private static final Pattern DURATION = Pattern.compile("([0-9]+)([tsm]?)");

    record Grant(int ticks, double chance) {
        boolean rolls() {
            return ticks > 0 && (chance == 1 || ThreadLocalRandom.current().nextDouble() < chance);
        }
    }

    record Shield(boolean enabled, boolean absorbExcess, boolean disabledByHunger, int minimumFood,
                  double exhaustionPerDamage, double reductionFraction, double maximumReduction,
                  double minimumDamage, double weaknessMultiplier) {
        private static final Shield DEFAULT = new Shield(true, true, true, 4, 2, 1, 64, 0, 2);

        static Shield read(ConfigurationSection config) {
            var section = config.getConfigurationSection("satiated-shield");
            if (section == null) return DEFAULT;
            return new Shield(section.getBoolean("enabled", true), section.getBoolean("absorb-excess", true),
                    section.getBoolean("disable-with-hunger", true), (int) number(section, "minimum-food", 4, 1, 20),
                    number(section, "exhaustion-per-damage", 2, 0, 40),
                    number(section, "reduction-fraction", 1, 0, 1),
                    number(section, "maximum-reduction", 64, 0, Integer.MAX_VALUE),
                    number(section, "minimum-damage", 0, 0, Integer.MAX_VALUE),
                    number(section, "weakness-multiplier", 2, 1, Integer.MAX_VALUE));
        }

        private static double number(ConfigurationSection section, String name, double fallback,
                                     double minimum, double maximum) {
            Object configured = section.get(name, fallback);
            if (configured instanceof Number n && Double.isFinite(n.doubleValue())
                    && n.doubleValue() >= minimum && n.doubleValue() <= maximum) {
                return n.doubleValue();
            }
            throw new IllegalArgumentException("satiated-shield." + name + " must be between " + minimum + " and " + maximum);
        }
    }

    private record TagRule(Key tag, Map<String, Grant> effects) {}

    private final Map<Key, Map<String, Grant>> defaults;
    private final List<TagRule> tags;
    private final Map<Key, Map<String, Grant>> foods;
    private final double flatulenceBoost;
    private final Shield shield;

    private CuisineEffectRules(Map<Key, Map<String, Grant>> defaults, List<TagRule> tags,
                               Map<Key, Map<String, Grant>> foods, double flatulenceBoost, Shield shield) {
        this.defaults = defaults;
        this.tags = List.copyOf(tags);
        this.foods = Map.copyOf(foods);
        this.flatulenceBoost = flatulenceBoost;
        this.shield = shield;
    }

    static CuisineEffectRules defaults(KaleidoscopeCookeryPlugin plugin) {
        try (var reader = new InputStreamReader(Objects.requireNonNull(plugin.getResource("cuisine-effects.json")),
                StandardCharsets.UTF_8)) {
            Map<Key, Map<String, Grant>> records = new HashMap<>();
            for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                Map<String, Grant> effects = new HashMap<>();
                for (var effect : entry.getValue().getAsJsonObject().entrySet()) {
                    effects.put(effect.getKey(), new Grant(effect.getValue().getAsInt(), 1));
                }
                records.put(Key.of("kaleidoscopecookery:" + entry.getKey()), Map.copyOf(effects));
            }
            return new CuisineEffectRules(Map.copyOf(records), List.of(), Map.of(), .75, Shield.DEFAULT);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not load built-in cuisine effects", failure);
        }
    }

    CuisineEffectRules configured(KaleidoscopeCookeryPlugin plugin) throws IOException, InvalidConfigurationException {
        var file = plugin.getDataFolder().toPath().resolve(FILE).toFile();
        if (!file.exists()) plugin.saveResource(FILE, false);
        YamlConfiguration config = new YamlConfiguration();
        // Item ids can contain dots and slashes. Treat the whole selector as a single YAML key.
        config.options().pathSeparator((char) 31);
        config.load(file);
        Map<Key, Map<String, Grant>> foods = new HashMap<>();
        List<TagRule> tags = new ArrayList<>();
        var entries = config.getConfigurationSection("foods");
        if (entries == null && config.contains("foods")) throw new IllegalArgumentException("foods must be a map");
        if (entries != null) for (String selector : entries.getKeys(false)) {
            boolean tag = selector.startsWith("#");
            Key item = parseKey(tag ? selector.substring(1) : selector);
            var section = entries.getConfigurationSection(selector);
            if (section == null) throw new IllegalArgumentException(selector + " must contain a map of effects");
            Map<String, Grant> effects = new HashMap<>();
            for (String effect : section.getKeys(false)) {
                if (!EFFECTS.contains(effect)) throw new IllegalArgumentException(selector + " has unknown effect " + effect);
                try {
                    effects.put(effect, grant(section.get(effect)));
                } catch (IllegalArgumentException invalid) {
                    throw new IllegalArgumentException(selector + " / " + effect + " " + invalid.getMessage(), invalid);
                }
            }
            if (tag) tags.add(new TagRule(item, Map.copyOf(effects)));
            else foods.put(item, Map.copyOf(effects));
        }
        double boost = config.getDouble("flatulence-boost", .75);
        if (!Double.isFinite(boost) || boost < 0) {
            throw new IllegalArgumentException("flatulence-boost must be a finite nonnegative number");
        }
        return new CuisineEffectRules(config.getBoolean("use-defaults", true) ? defaults : Map.of(), tags, foods, boost, Shield.read(config));
    }

    private static Key parseKey(String value) {
        var id = NamespacedKey.fromString(value);
        if (id == null || !value.contains(":")) throw new IllegalArgumentException("Invalid item or tag id " + value);
        return Key.of(id.toString());
    }

    private static Grant grant(Object value) {
        if (Boolean.FALSE.equals(value)) return new Grant(0, 0);
        double chance = 1;
        if (value instanceof ConfigurationSection section) {
            Object configured = section.get("chance", 1);
            if (!(configured instanceof Number number) || !Double.isFinite(number.doubleValue())
                    || number.doubleValue() < 0 || number.doubleValue() > 1) {
                throw new IllegalArgumentException("chance must be between 0 and 1");
            }
            chance = number.doubleValue();
            value = section.get("duration");
        }
        var match = DURATION.matcher(String.valueOf(value));
        if (!match.matches()) throw new IllegalArgumentException("duration must be a positive number such as 20s, 400t or 1m");
        int factor = switch (match.group(2)) {
            case "t" -> 1;
            case "m" -> 1200;
            default -> 20;
        };
        try {
            int ticks = Math.multiplyExact(Integer.parseInt(match.group(1)), factor);
            if (ticks == 0) throw new IllegalArgumentException("duration must be positive; use false to remove an effect");
            return new Grant(ticks, chance);
        } catch (ArithmeticException | NumberFormatException overflow) {
            throw new IllegalArgumentException("duration is too large", overflow);
        }
    }

    double flatulenceBoost() {
        return flatulenceBoost;
    }

    Shield shield() { return shield; }

    Map<String, Grant> match(Key id) {
        Map<String, Grant> original = defaults.getOrDefault(id, Map.of());
        Map<String, Grant> exact = foods.get(id);
        if (tags.isEmpty() && exact == null) return original;
        Map<String, Grant> combined = new HashMap<>(original);
        for (TagRule rule : tags) {
            if (ItemTags.instance().matchesId(rule.tag(), id)) combined.putAll(rule.effects());
        }
        if (exact != null) combined.putAll(exact);
        return combined;
    }
}
