package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import com.dirges.kaleidoscope.runtime.recipe.IngredientSelectors;
import org.bukkit.event.*;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.momirealms.craftengine.core.plugin.CraftEngine;

public final class PressingRecipes extends RetainingSectionParser implements Listener {
    public record Recipe(Set<String> ingredients, String fluid, int amount) {
        public Recipe {
            ingredients = Set.copyOf(ingredients);
            if (ingredients.isEmpty() || amount < 1 || amount > 1000) throw new IllegalArgumentException("Invalid pressing tub recipe");
        }
    }
    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern pressing tub recipes");
    private final Map<String, Recipe> pending = new LinkedHashMap<>();
    private volatile List<Recipe> recipes = List.of();
    private volatile List<Recipe> sources = List.of();
    private boolean failed;
    public PressingRecipes(AddonPlugin plugin) { this.plugin = plugin;net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this); }
    @Override public Key type() { return Key.of("kaleidoscope_tavern:pressing_recipes"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) { super.setErrorHandler(error -> { failed = true; handler.accept(error); }); }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        Set<String> ingredients = new LinkedHashSet<>();
        for (String ingredient : data.getStringList("ingredients")) ingredients.addAll(IngredientSelectors.parse(ingredient));
        pending.put(id.asString(), new Recipe(ingredients, data.getNonNullIdentifier("fluid").asString(), data.getInt("amount", 125)));
    }
    @Override public void postProcess() {
        if (!failed) {var source=List.copyOf(pending.values());var resolved=resolve(source);sources=source;recipes=resolved;}
        else plugin.getLogger().warning("CE pressing tub recipe reload failed; retaining previous recipes.");
    }
    private static List<Recipe> resolve(List<Recipe> source) {
        var selectors=IngredientSelectors.ce();var result=new ArrayList<Recipe>();
        for(var recipe:source){var choices=selectors.resolve(recipe.ingredients());if(!choices.isEmpty())result.add(new Recipe(choices,recipe.fluid(),recipe.amount()));}
        return List.copyOf(result);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void nativeReload(ServerResourcesReloadedEvent event) {
        if(CraftEngine.instance().isReloading())return;
        try{recipes=resolve(sources);}catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Pressing tags failed to reload; previous recipes retained",error);}
    }
    public Recipe match(String ingredient) { return recipes.stream().filter(recipe -> recipe.ingredients.contains(ingredient)).findFirst().orElse(null); }
    public List<Recipe> all() { return recipes; }
}
