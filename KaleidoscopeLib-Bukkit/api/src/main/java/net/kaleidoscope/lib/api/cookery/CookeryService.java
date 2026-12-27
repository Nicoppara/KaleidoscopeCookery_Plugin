package net.kaleidoscope.lib.api.cookery;

import java.util.*;
import org.bukkit.inventory.ItemStack;

/** Shared kitchen content access. Recipe and gameplay contracts will be added during migration. */
public interface CookeryService {
    String NAMESPACE = "kaleidoscopecookery";
    record ContentState(long revision, boolean ready, String craftEngineVersion, Set<String> itemIds) {
        public ContentState { itemIds = Collections.unmodifiableSet(new TreeSet<>(itemIds)); }
    }
    ContentState content();
    Optional<ItemStack> createItem(String id);
    Optional<String> identify(ItemStack stack);
}
