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
import java.util.function.Function;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import org.bukkit.event.*;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import com.dirges.kaleidoscope.runtime.recipe.IngredientSelectors;

public final class BarrelRecipes extends RetainingSectionParser implements Listener {
    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern barrel recipes");
    private final Map<String, BarrelRecipe> pending = new LinkedHashMap<>();
    private record Bucket(String fluid, int slots) { }
    static final class Snapshot {
        private final Map<String,BarrelRecipe> recipes;
        private final Map<Bucket,List<BarrelRecipe>> available = new HashMap<>();
        private final Map<Bucket,List<BarrelRecipe>> missing = new HashMap<>();
        private final List<BarrelRecipe> active;
        Snapshot(Map<String,BarrelRecipe> recipes, java.util.function.Predicate<String> buildable) {
            this.recipes = recipes;
            List<BarrelRecipe> serving = new ArrayList<>();
            for (var recipe : recipes.values()) {
                boolean valid = buildable.test(recipe.result()) && recipe.carriers().stream().anyMatch(buildable)
                        && recipe.ingredients().stream().allMatch(group -> group.stream().anyMatch(buildable));
                var bucket = new Bucket(recipe.fluid(), recipe.ingredients().size());
                (valid ? available : missing).computeIfAbsent(bucket, ignored -> new ArrayList<>()).add(recipe);
                if (valid) serving.add(recipe);
            }
            this.active = List.copyOf(serving);
        }

        BarrelRecipe match(String fluid, List<String> ingredients) {
            for (var recipe : available.getOrDefault(new Bucket(fluid, ingredients.size()), List.of()))
                if (recipe.matches(fluid, ingredients)) return recipe;
            return null;
        }

        boolean unavailable(String fluid, List<String> ingredients) {
            for (var recipe : missing.getOrDefault(new Bucket(fluid, ingredients.size()), List.of())) {
                if (recipe.matches(fluid, ingredients)) return true;
                // A tag may be empty during provider recovery. Keep the batch only if all known slots fit.
                if (recipe.ingredients().stream().anyMatch(Set::isEmpty)
                        && fitsKnownSlots(recipe.ingredients(), ingredients, 0, 0)) return true;
            }
            return false;
        }

        private static boolean fitsKnownSlots(List<Set<String>> groups, List<String> input, int slot, int used) {
            if (slot == groups.size()) return true;
            var choices = groups.get(slot);
            for (int i=0; i<input.size(); i++) {
                if ((used & (1<<i)) != 0 || !choices.isEmpty() && !choices.contains(input.get(i))) continue;
                if (fitsKnownSlots(groups, input, slot+1, used | (1<<i))) return true;
            }
            return false;
        }
    }
    private volatile Snapshot current = new Snapshot(Map.of(), key -> false);
    private volatile boolean ready;
    static boolean available(String id) {
        if (id == null || id.isBlank() || "minecraft:air".equals(id)) return false;
        var item = net.momirealms.craftengine.core.item.Item.byId(Key.of(id));
        return item != null && !item.isEmpty();
    }
    Snapshot snapshot() { return ready ? current : null; }
    boolean live(Snapshot view) { return ready && current == view; }
    private volatile Map<String, BarrelRecipe> sources = Map.of();
    private boolean failed;
    public BarrelRecipes(AddonPlugin plugin) { this.plugin = plugin; net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this); }
    @Override public Key type() { return Key.of("kaleidoscope_tavern:barrel_recipes"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { ready = false; pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) {
        super.setErrorHandler(error -> { failed = true; handler.accept(error); });
    }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection section) {

        List<Set<String>> ingredients = section.getStringList("ingredients").stream().map(IngredientSelectors::parse).toList();
        Set<String> carriers = new HashSet<>();for(String value:section.getStringList("carriers"))carriers.addAll(IngredientSelectors.parse(value));
        if(carriers.isEmpty())throw new IllegalArgumentException("Barrel carrier selector is required: "+id);
        pending.put(id.asString(), new BarrelRecipe(id.asString(), section.getNonNullIdentifier("fluid").asString(), ingredients, carriers,
                section.getNonNullIdentifier("result").asString(), section.getInt("unit_time", 2400)));
    }
    @Override public void postProcess() {
        if (!failed) {
            var source=Collections.unmodifiableMap(new LinkedHashMap<>(pending));
            var resolved=resolve(source);
            current = new Snapshot(resolved, BarrelRecipes::available);
            sources=source;
            ready = !source.isEmpty();
        }
        else plugin.getLogger().warning("CE barrel recipe reload failed; retaining previous recipes.");
    }
    private Map<String,BarrelRecipe> resolve(Map<String,BarrelRecipe> source) {
        Map<String,BarrelRecipe> result=new LinkedHashMap<>();
        var selectors=IngredientSelectors.ce();
        source.forEach((id,recipe)->result.put(id,resolve(recipe,selectors)));
        return Collections.unmodifiableMap(result);
    }
    static BarrelRecipe resolve(BarrelRecipe source,Function<String,List<String>> tags) {
        return resolve(source,new IngredientSelectors(tags));
    }
    private static BarrelRecipe resolve(BarrelRecipe source,IngredientSelectors selectors) {
        return new BarrelRecipe(source.id(),source.fluid(),selectors.resolve(source.ingredients()),selectors.resolve(source.carriers()),source.result(),source.unitTime());
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void nativeReload(ServerResourcesReloadedEvent event) {
        if (CraftEngine.instance().isReloading()) return;
        if (!ready) return;
        try { current = new Snapshot(resolve(sources), BarrelRecipes::available); }
        catch (RuntimeException error) { plugin.getLogger().log(java.util.logging.Level.WARNING,"Barrel tags changed invalidly; retaining previous recipes",error); }
    }
    public BarrelRecipe match(String fluid, List<String> ingredients) { return current.match(fluid, ingredients); }
    public BarrelRecipe get(String id) { return current.recipes.get(id); }
    public Collection<BarrelRecipe> all() { return current.active; }
}
