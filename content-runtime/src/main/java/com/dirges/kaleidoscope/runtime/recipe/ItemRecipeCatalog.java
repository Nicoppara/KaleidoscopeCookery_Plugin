package com.dirges.kaleidoscope.runtime.recipe;

import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** CE owns templates, IDs and section errors. Publish source and derived indexes as one generation. */
public abstract class ItemRecipeCatalog<D, S> extends RetainingSectionParser implements Listener {
    private record Generation<D, S>(Map<Key, D> source, S index, long revision) { }

    private final AddonPlugin plugin;
    private final Key type;
    private final LoadingStage stage;
    private Map<Key, D> pending = Map.of();
    private volatile Generation<D, S> active;
    private Generation<D, S> prepared;

    protected ItemRecipeCatalog(AddonPlugin plugin, String id, String stage, S empty) {
        this.plugin = plugin;
        this.type = Key.of(id);
        this.stage = new LoadingStage(stage);
        this.active = new Generation<>(Map.of(), empty, 0);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this);
    }

    @Override public final Key type() { return this.type; }
    @Override public final String[] sectionId() { return new String[]{this.type.asString()}; }
    @Override public final LoadingStage loadingStage() { return this.stage; }
    @Override public final List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public final int count() { return this.pending.size(); }
    protected final S index() { return this.active.index(); }
    public final long revision() { return this.active.revision(); }

    @Override
    public final void preProcess() {
        this.prepared = null;
        this.pending = new LinkedHashMap<>();
        clearIdToPath();
    }

    @Override
    protected final void parseSection(Pack pack, Path path, Key id, ConfigSection section) {
        D definition = read(id, section);
        if (definition != null) this.pending.put(id, definition);
    }

    /** Null skips an optional definition whose provider is unavailable. */
    protected abstract D read(Key id, ConfigSection section);
    protected abstract S compile(Map<Key, D> source, IngredientSelectors selectors);

    @Override
    protected final synchronized void validateSnapshot() {
        this.prepared = resolve(Collections.unmodifiableMap(this.pending));
    }

    @Override
    public final synchronized void postProcess() {
        if (this.prepared == null) {
            this.pending = this.active.source();
            this.plugin.getLogger().warning(this.type + ": CE reload failed; retaining previous recipes.");
            return;
        }
        this.active = this.prepared;
        this.pending = this.active.source();
        this.prepared = null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public final synchronized void nativeReload(ServerResourcesReloadedEvent event) {
        if (CraftEngine.instance().isReloading()) return;
        try {
            this.active = resolve(this.active.source());
        } catch (RuntimeException error) {
            this.plugin.getLogger().log(Level.WARNING, this.type + ": tag resolution failed; retaining previous recipes", error);
        }
    }

    private Generation<D, S> resolve(Map<Key, D> source) {
        S index = Objects.requireNonNull(compile(source, IngredientSelectors.ce()));
        return new Generation<>(source, index, this.active.revision() + 1);
    }
}
