package net.kaleidoscope.cookery.hint;

import net.kaleidoscope.cookery.recipe.RecipeStation;
import net.kaleidoscope.cookery.render.IngredientTicker;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import org.bukkit.plugin.Plugin;

public final class HintService {
    private final Plugin plugin;
    private final IngredientTicker ticker;
    private final HintAudience audience = new HintAudience();
    private final HintFocus focus;
    private final IngredientHints.Style style;
    private final IngredientHints.Labels labels;

    public HintService(Plugin plugin, SectionNode config, IngredientTicker ticker) {
        this.plugin = plugin;
        this.ticker = ticker;
        style = IngredientHints.Style.load(config);
        focus = config.getStringOrDefault("ce", Route.from("visibility")).equalsIgnoreCase("ray")
                ? new HintFocus(plugin) : null;
        labels = IngredientHints.labels(style);
    }

    public IngredientHints create(RecipeStation station) {
        return new IngredientHints(plugin, station, audience, focus, style, labels, ticker);
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(focus == null ? audience : focus, plugin);
        if (focus != null) {
            focus.start();
        }
    }

    public void stop() {
        audience.clear();
        if (focus != null) {
            focus.stop();
        }
    }
}
