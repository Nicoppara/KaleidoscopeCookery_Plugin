package com.dirges.kaleidoscope.cookery;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

class CookeryCatalogTest {
    @Test void snapshotsFollowContentChangesAndOnlyIncludeKitchenNamespace() {
        Bridge ce = new Bridge(); AtomicBoolean active = new AtomicBoolean(true);
        CookeryCatalog service = new CookeryCatalog(ce, active::get);
        ce.ids = Set.of("kaleidoscopecookery:baozi", "other:food"); service.refresh();
        assertEquals(Set.of("kaleidoscopecookery:baozi"), service.content().itemIds());
        long first = service.content().revision(); service.refresh(); assertEquals(first, service.content().revision());
        ce.ids = Set.of("kaleidoscopecookery:noodles"); service.refresh(); assertTrue(service.content().revision() > first);
        assertThrows(UnsupportedOperationException.class, () -> service.content().itemIds().clear());
        active.set(false); assertFalse(service.content().ready()); assertTrue(service.content().itemIds().isEmpty());
    }
    @Test void reloadCannotExposeTheOldCatalogAndForeignIdsCannotBeBuilt() {
        Bridge ce = new Bridge(); CookeryCatalog service = new CookeryCatalog(ce, () -> true);
        service.refresh(); assertTrue(service.content().ready());
        ce.ready = false; assertFalse(service.content().ready());
        assertThrows(IllegalStateException.class, () -> service.createItem("kaleidoscopecookery:baozi"));
        assertThrows(IllegalArgumentException.class, () -> service.createItem("other:food"));
        ce.ready = true; service.refresh(); assertTrue(service.createItem("kaleidoscopecookery:missing").isEmpty());
        assertEquals("kaleidoscopecookery:missing", ce.last);
    }
    static class Bridge implements CraftEngineBridge {
        boolean ready = true; Set<String> ids = Set.of(); String last;
        public boolean available() { return true; }
        public boolean ready() { return ready; }
        public String version() { return "26.8.2"; }
        public Set<Capability> capabilities() { return Set.of(Capability.values()); }
        public Set<String> itemIds() { return ids; }
        public Optional<ItemStack> createItem(String id) { last = id; return Optional.empty(); }
        public Optional<String> itemId(ItemStack stack) { return Optional.empty(); }
        public AutoCloseable onReload(Runnable task) { return () -> {}; }
    }
}
