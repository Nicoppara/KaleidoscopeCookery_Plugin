package com.dirges.kaleidoscope.runtime.plugin;

import java.util.LinkedHashMap;
import java.util.Map;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;

/** Collect in CE declaration order and publish a single immutable lookup snapshot. */
public abstract class ItemSectionIndex<K, V, S> extends StagedSectionParser {
    protected final Map<K, V> pending = new LinkedHashMap<>();
    private volatile S active;

    protected ItemSectionIndex(String id, String label, S initial) {
        super(id, label, LoadingStages.ITEM);
        active = initial;
    }

    @Override public final int count() { return pending.size(); }

    @Override public final void preProcess() {
        pending.clear();
        clearIdToPath();
    }

    protected final S index() { return active; }

    /** Return null after reporting an invalid cross-entry constraint to keep the last good index. */
    protected abstract S compileIndex();

    @Override public final void postProcess() {
        if (loadFailed()) return;
        S next = compileIndex();
        if (next != null) active = next;
    }
}
