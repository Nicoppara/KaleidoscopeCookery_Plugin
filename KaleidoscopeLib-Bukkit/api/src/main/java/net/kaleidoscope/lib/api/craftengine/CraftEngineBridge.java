package net.kaleidoscope.lib.api.craftengine;

import java.util.Optional;
import java.util.Set;
import org.bukkit.inventory.ItemStack;

/** API-version differences stay in the host. Empty is a normal absent item, not a swallowed API failure. */
public interface CraftEngineBridge {
    enum Capability { ITEMS, ITEM_IDS, RELOAD_EVENTS, CONTENT_STATE, ITEM_CATALOG }
    boolean available();
    String version();
    Set<Capability> capabilities();
    /** True after initial content load and while no content reload is running. */
    default boolean ready() { return available(); }
    /** Stable snapshot of custom item keys. Call when ready; excludes vanilla items. */
    default Set<String> itemIds() { throw new UnsupportedOperationException("Item catalog unavailable"); }
    Optional<ItemStack> createItem(String namespacedId);
    Optional<String> itemId(ItemStack item);
    /** CE Item object from the matching provider; resolves constant model processors only. */
    default Optional<String> clientItemModel(Object item){throw new UnsupportedOperationException("Client item models unavailable");}
    default AutoCloseable networkItems(String id,int priority,NetworkItemProjection projection){throw new UnsupportedOperationException("CE network item projection unavailable");}
    /** Only CE versions with native brewing predicates can supply this during a recipe reload. */
    default Optional<Object> basePotionPredicate(String potionId) { return Optional.empty(); }
    /** CE BlockSounds to the configured SoundData, empty for a silent placement. */
    default Optional<?> blockPlaceSound(Object sounds) { throw new UnsupportedOperationException("CE block sounds unavailable"); }
    default boolean renderHasOffset(Object renderer){throw new UnsupportedOperationException("CE renderer compatibility unavailable");}
    /** Callback is delivered after CE's reload event on its event thread. Schedule world work explicitly. */
    AutoCloseable onReload(Runnable callback);
}
