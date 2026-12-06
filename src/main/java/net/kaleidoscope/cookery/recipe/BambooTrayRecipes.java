package net.kaleidoscope.cookery.recipe;

import net.kaleidoscope.cookery.api.ItemTags;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;

public final class BambooTrayRecipes {
    public enum Weather { DRYING, WETTING }

    public record Recipe(Weather weather, Key input, boolean tag, Key output, int ticks) {
        boolean matches(Weather weather, Item item) {
            return this.weather == weather && (tag ? ItemTags.instance().matches(input, item) : input.equals(item.id()));
        }
    }

    private static final String FILE = "bamboo-tray.yml";
    private static volatile List<Recipe> recipes = List.of();

    private BambooTrayRecipes() {}

    public static Recipe match(Weather weather, Item item) {
        for (Recipe recipe : recipes) if (recipe.matches(weather, item)) return recipe;
        return null;
    }

    public static void reload(KaleidoscopeCookeryPlugin plugin) {
        try {
            var file = plugin.getDataFolder().toPath().resolve(FILE).toFile();
            if (!file.exists()) plugin.saveResource(FILE, false);
            var config = new YamlConfiguration();
            config.load(file);
            if (!config.isList("recipes")) throw new IllegalArgumentException("recipes must be a list");
            List<Recipe> result = new ArrayList<>();
            for (var entry : config.getList("recipes", List.of())) {
                if (!(entry instanceof java.util.Map<?, ?> record)) {
                    throw new IllegalArgumentException("each recipe must contain weather, input, output and ticks");
                }
                String subject = String.valueOf(record.get("input"));
                boolean tag = subject.startsWith("#");
                Key input = key(tag ? subject.substring(1) : subject);
                Key output = key(String.valueOf(record.get("output")));
                Weather weather = Weather.valueOf(String.valueOf(record.get("weather")).toUpperCase(java.util.Locale.ROOT));
                if (!(record.get("ticks") instanceof Integer ticks) || ticks < 1) {
                    throw new IllegalArgumentException(subject + " requires a positive tick count");
                }
                result.add(new Recipe(weather, input, tag, output, ticks));
            }
            recipes = List.copyOf(result);
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException | IllegalArgumentException invalid) {
            plugin.getLogger().warning("Keeping previous bamboo tray recipes: " + invalid.getMessage());
        }
    }

    private static Key key(String id) {
        var namespaced = NamespacedKey.fromString(id);
        if (!id.contains(":") || namespaced == null) throw new IllegalArgumentException("Invalid item id " + id);
        return Key.of(namespaced.toString());
    }
}
