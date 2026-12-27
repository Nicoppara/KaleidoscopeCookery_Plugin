package com.dirges.kaleidoscope.tavern.mixology;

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

/** The original cocktail ingredient/color tags, with container and quality rules in CE data. */
public final class CocktailIngredients extends RetainingSectionParser implements Listener {
    public record Ingredient(int color, String container, int minimumQuality) { }
    record Definition(Set<String> selectors, Ingredient ingredient, boolean metadataOnly, boolean colorDefined) {
        Definition { selectors=Set.copyOf(selectors);if(selectors.isEmpty())throw new IllegalArgumentException("Empty cocktail ingredient selectors"); }
    }
    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern cocktail ingredients");
    private final Map<String, Definition> pending = new LinkedHashMap<>();
    private volatile Map<String, Definition> sources = Map.of();
    private volatile Map<String, Ingredient> ingredients = Map.of();
    private boolean failed;
    public CocktailIngredients(AddonPlugin plugin) { this.plugin = plugin;net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this); }
    @Override public Key type() { return Key.of("kaleidoscope_tavern:cocktail_ingredients"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) { super.setErrorHandler(error -> { failed = true; handler.accept(error); }); }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        int color = data.getInt("color", -1), minimum = data.getInt("minimum_quality", 0);
        if (color < -1 || color > 0xffffff || minimum < 0 || minimum > 6) throw new IllegalArgumentException("Invalid cocktail color or minimum quality");
        String container = data.getString("container", "");
        if (!container.isEmpty()) IngredientSelectors.identifier(container);
        Set<String> selectors=new LinkedHashSet<>();
        for(String selector:data.getStringList("ingredients",List.of(id.asString())))selectors.addAll(IngredientSelectors.parse(selector));
        pending.put(id.asString(), new Definition(selectors,new Ingredient(color, container, minimum),data.getBoolean("metadata_only",false),data.containsKey("color")));
    }
    @Override public void postProcess() {
        if (!failed) {var source=Map.copyOf(pending);var resolved=resolve(source,IngredientSelectors.ce());sources=source;ingredients=resolved;}
        else plugin.getLogger().warning("CE cocktail ingredient reload failed; retaining previous ingredients.");
    }
    static Map<String,Ingredient> resolve(Map<String,Definition> source,IngredientSelectors selectors) {
        var result=new LinkedHashMap<String,Ingredient>();
        var entries=new ArrayList<>(source.entrySet());
        // Colored tags precede the uncolored admission tag; explicit literals and metadata override afterward.
        entries.sort(Comparator.<Map.Entry<String,Definition>>comparingInt(entry->{var value=entry.getValue();return value.metadataOnly?3:value.selectors.stream().noneMatch(item->item.startsWith("#"))?2:value.ingredient.color>=0?0:1;}).thenComparing(Map.Entry::getKey));
        for(var entry:entries){var definition=entry.getValue();for(String id:selectors.resolve(definition.selectors)){
            if(definition.metadataOnly){var previous=result.get(id);if(previous!=null)result.put(id,new Ingredient(definition.colorDefined?definition.ingredient.color:previous.color,definition.ingredient.container,definition.ingredient.minimumQuality));}
            else if(definition.selectors.stream().noneMatch(item->item.startsWith("#")))result.put(id,definition.ingredient);
            else result.putIfAbsent(id,definition.ingredient);
        }}
        return Map.copyOf(result);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void nativeReload(ServerResourcesReloadedEvent event) {
        if(CraftEngine.instance().isReloading())return;
        try{ingredients=resolve(sources,IngredientSelectors.ce());}catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Cocktail ingredient tags failed to reload; previous catalog retained",error);}
    }
    public Ingredient get(String item) { return ingredients.get(item); }
    public Set<String> items() { return ingredients.keySet(); }
}
