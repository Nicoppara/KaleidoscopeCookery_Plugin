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

/** Container mappings are CE data, including other addons' liquids that can become vinegar. */
public final class BarrelFluids extends RetainingSectionParser {
    public record Container(String fluid, String filled, String empty, int amount) {
        public Container { if (amount < 1 || amount > 4000) throw new IllegalArgumentException("Fluid container amount must be 1..4000 mB"); }
    }
    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern fluid containers");
    private final Map<String, Container> pending = new LinkedHashMap<>();
    private volatile List<Container> containers = List.of();
    private volatile boolean ready;
    private volatile Set<String> fluids = Set.of();
    Set<String> snapshot() { return ready ? fluids : null; }
    boolean live(Set<String> view) { return ready && view == fluids; }
    private boolean failed;
    public BarrelFluids(AddonPlugin plugin) { this.plugin = plugin; }
    @Override public Key type() { return Key.of("kaleidoscope_tavern:barrel_fluids"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { ready = false; pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) { super.setErrorHandler(error -> { failed = true; handler.accept(error); }); }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        pending.put(id.asString(), new Container(data.getNonNullIdentifier("fluid").asString(), id.asString(), data.getNonNullIdentifier("empty").asString(), data.getInt("amount", 1000)));
    }
    @Override public void postProcess() {
        if (!failed) {
            var known = new HashSet<String>();
            for (var container : pending.values()) {
                if (BarrelRecipes.available(container.filled()) && BarrelRecipes.available(container.empty())) known.add(container.fluid());
            }
            containers = List.copyOf(pending.values());
            fluids = Collections.unmodifiableSet(known);
            ready = true;
        }
        else plugin.getLogger().warning("CE barrel fluid reload failed; retaining previous containers.");
    }
    public Container filled(String item) { return containers.stream().filter(value -> value.filled.equals(item)).findFirst().orElse(null); }
    public Container empty(String item, String fluid, int amount) { return containers.stream().filter(value -> value.empty.equals(item) && value.fluid.equals(fluid) && value.amount <= amount).findFirst().orElse(null); }
    public boolean container(String item) { return containers.stream().anyMatch(value -> value.empty.equals(item) || value.filled.equals(item)); }
}
