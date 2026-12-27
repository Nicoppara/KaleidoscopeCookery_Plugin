package com.dirges.kaleidoscope.runtime.recipe;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import org.bukkit.event.*;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.momirealms.craftengine.core.plugin.CraftEngine;

public final class RecipeBook extends RetainingSectionParser implements Listener {
    private final AddonPlugin plugin;
    private final LoadingStage stage;
    private final Map<Key, StationRecipe> pending = new LinkedHashMap<>();
    private boolean failed;
    private final StationOverrides overrides;
    public StationOverrides overrides() { return overrides; }
    private volatile List<StationRecipe> sources = List.of();

    public RecipeBook(AddonPlugin plugin, Set<String> editableStations) {
        this.plugin = plugin;
        try { overrides = new StationOverrides(plugin.context().dataDirectory(), editableStations); }
        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
        this.stage = new LoadingStage(plugin.namespace() + " workstation recipes");
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
    }

    @Override public Key type() { return Key.of(plugin.namespace() + ":recipes"); }
    @Override public String[] sectionId() { return new String[]{plugin.namespace() + ":recipes"}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) {
        super.setErrorHandler(error -> { failed = true; handler.accept(error); });
    }

    @Override
    protected void parseSection(Pack pack, Path path, Key id, ConfigSection section) {

        List<Set<String>> ingredients = new ArrayList<>();
        for (String group : section.getStringList("ingredients")) ingredients.add(IngredientSelectors.parse(group));
        pending.put(id, new StationRecipe(id.asString(), section.getString("station", ""), ingredients,
                section.getString("result", ""), section.getInt("count", 1), section.getInt("ticks", 100),
                section.getString("carrier", ""), section.getString("remainder", "")));
    }

    @Override public void postProcess() {
        if (!failed) {var source=List.copyOf(pending.values());var resolved=resolve(source);sources=source;overrides.publish(resolved);}
        else plugin.getLogger().warning("CE recipe reload failed; retaining previous workstation recipes.");
    }
    private static List<StationRecipe> resolve(List<StationRecipe> source) {
        var selectors=IngredientSelectors.ce();var result=new ArrayList<StationRecipe>();
        for(var recipe:source){var groups=selectors.resolve(recipe.ingredients());if(groups.stream().anyMatch(Set::isEmpty))continue;
            result.add(new StationRecipe(recipe.id(),recipe.station(),groups,recipe.result(),recipe.count(),recipe.ticks(),recipe.carrier(),recipe.remainder()));}
        return List.copyOf(result);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void nativeReload(ServerResourcesReloadedEvent event) {
        if(CraftEngine.instance().isReloading())return;
        try{overrides.publish(resolve(sources));}catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Workstation tags failed to reload; previous recipes retained",error);}
    }

    public List<StationRecipe> all() { return overrides.all(); }

    public StationRecipe match(String station, List<String> items) {
        return all().stream().filter(recipe -> recipe.station().equals(station) && recipe.matches(items))
                .sorted(Comparator.comparingInt(recipe -> recipe.ingredients().stream().mapToInt(Set::size).sum()))
                .findFirst().orElse(null);
    }

    public boolean accepts(String station, String item) {
        return all().stream().anyMatch(recipe -> recipe.station().equals(station) && recipe.accepts(item));
    }
}
