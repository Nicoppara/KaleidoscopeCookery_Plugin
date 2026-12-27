package com.dirges.kaleidoscope.cookery;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import net.kaleidoscope.lib.api.cookery.CookeryService;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import org.bukkit.inventory.ItemStack;

/** The namespace and IDs remain those of the existing kitchen content pack. */
final class CookeryCatalog implements CookeryService {
    private final CraftEngineBridge bridge;
    private final BooleanSupplier active;
    private final AtomicReference<ContentState> state;
    CookeryCatalog(CraftEngineBridge bridge, BooleanSupplier active) {
        this.bridge = bridge; this.active = active;
        state = new AtomicReference<>(new ContentState(0, false, bridge.version(), Set.of()));
    }
    void invalidate() {
        state.updateAndGet(old -> new ContentState(old.revision() + 1, false, bridge.version(), Set.of()));
    }
    void refresh() {
        if (!active.getAsBoolean() || !bridge.ready()) { invalidateIfNeeded(); return; }
        Set<String> ids = new TreeSet<>();
        for (String id : bridge.itemIds()) if (owns(id)) ids.add(id);
        if (!bridge.ready()) { invalidateIfNeeded(); return; }
        state.updateAndGet(old -> old.ready() && old.itemIds().equals(ids) ? old
                : new ContentState(old.revision() + 1, true, bridge.version(), ids));
    }
    private void invalidateIfNeeded() { if (state.get().ready()) invalidate(); }
    @Override public ContentState content() {
        if (!active.getAsBoolean() || !bridge.ready()) invalidateIfNeeded();
        return state.get();
    }
    @Override public Optional<ItemStack> createItem(String id) {
        if (!owns(id)) throw new IllegalArgumentException("Expected a " + NAMESPACE + ": item ID");
        if (!content().ready()) throw new IllegalStateException("Kitchen content is not ready");
        return bridge.createItem(id);
    }
    @Override public Optional<String> identify(ItemStack stack) {
        if (!content().ready()) return Optional.empty();
        return bridge.itemId(stack).filter(CookeryCatalog::owns);
    }
    private static boolean owns(String id) { return id != null && id.startsWith(NAMESPACE + ":"); }
}
