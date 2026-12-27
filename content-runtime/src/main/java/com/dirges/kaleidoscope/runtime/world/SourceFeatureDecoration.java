package com.dirges.kaleidoscope.runtime.world;

import com.dirges.kaleidoscope.runtime.world.compat.SourceFeatureDecorationCompat;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Reuses CraftEngine's parsed placed features and biome predicates, executing them in their
 * exact vanilla generation step across MC 1.21.1-26.3.
 */
public final class SourceFeatureDecoration implements AutoCloseable, Listener {
    public record Profile(Key key, String decorationStepName, int slot, Supplier<String> label) {
        public Profile(String id, String decorationStepName, int slot) {
            this(Key.of(id), Objects.requireNonNull(decorationStepName, "decorationStepName"), slot, () -> id);
        }
    }

    private final SourceFeatureDecorationCompat delegate;

    public SourceFeatureDecoration(ClassLoader loader, List<Profile> profiles) {
        this.delegate = new SourceFeatureDecorationCompat(loader, List.copyOf(profiles));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reloaded(CraftEngineReloadEvent ignored) {
        this.delegate.run();
    }

    @Override
    public void close() {
        this.delegate.close();
    }
}
