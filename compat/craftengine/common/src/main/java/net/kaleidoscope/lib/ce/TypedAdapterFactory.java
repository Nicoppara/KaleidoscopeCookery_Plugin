package net.kaleidoscope.lib.ce;

import java.util.*;
import net.kaleidoscope.lib.api.craftengine.*;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.block.BlockSounds;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Material;
import org.bukkit.event.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Compiled for each supported CE dependency; no reflective API calls. */
public final class TypedAdapterFactory implements CraftEngineAdapterFactory {
    @Override public CraftEngineBridge create(Plugin host, Plugin ce) {
        return new CraftEngineBridge() {
            public boolean available() { return ce.isEnabled(); }
            public String version() { return ce.getDescription().getVersion(); }
            public Set<Capability> capabilities() { return available() ? Set.of(Capability.values()) : Set.of(); }
            public boolean ready() { return available() && ContentReadiness.ready(); }
            private void requireReady() { if (!ready()) throw new IllegalStateException("CraftEngine content is loading, reloading or unavailable"); }
            public Optional<ItemStack> createItem(String id) {
                if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) throw new IllegalArgumentException("Expected namespace:item");
                requireReady();
                if (id.startsWith("minecraft:")) {
                    Material material = Material.matchMaterial(id);
                    return material == null || material.isAir() || !material.isItem() ? Optional.empty() : Optional.of(new ItemStack(material));
                }
                var definition = CraftEngineItems.byId(Key.of(id));
                if (definition == null) return Optional.empty();
                ItemStack result = definition.buildBukkitItem();
                return result == null || result.getType().isAir() ? Optional.empty() : Optional.of(result.clone());
            }
            public Optional<String> itemId(ItemStack item) {
                if (!available()) throw new IllegalStateException("CraftEngine is disabled");
                Objects.requireNonNull(item);
                if (item.getType().isAir()) return Optional.empty();
                Key custom = CraftEngineItems.getCustomItemId(item);
                return Optional.of(custom == null ? item.getType().getKey().toString() : custom.asString());
            }
            public Set<String> itemIds() {
                requireReady(); Set<String> keys = new TreeSet<>();
                CraftEngineItems.loadedItems().keySet().forEach(key -> keys.add(key.asString()));
                requireReady(); return Collections.unmodifiableSet(keys);
            }
            public Optional<String> clientItemModel(Object item){requireReady();return ClientItemModels.resolve(item);}
            public AutoCloseable networkItems(String id,int priority,NetworkItemProjection projection){return NetworkItems.register(host,id,priority,projection);}
            public Optional<Object> basePotionPredicate(String id) { return RecipePredicates.basePotion(id); }
            public Optional<?> blockPlaceSound(Object sounds) {
                // Each adapter compiles the native signature. CE 26.12 wraps SoundData in Optional.
                Object sound = ((BlockSounds) sounds).placeSound();
                return sound instanceof Optional<?> optional ? optional : Optional.ofNullable(sound);
            }
            public boolean renderHasOffset(Object renderer){return NetworkItems.renderHasOffset(renderer);}
            public AutoCloseable onReload(Runnable callback) {
                if (!available()) throw new IllegalStateException("CraftEngine is disabled");
                Objects.requireNonNull(callback);
                Listener listener = new Listener() {
                    @EventHandler(priority = EventPriority.MONITOR)
                    public void reload(CraftEngineReloadEvent event) { callback.run(); }
                };
                host.getServer().getPluginManager().registerEvents(listener, host);
                return () -> HandlerList.unregisterAll(listener);
            }
        };
    }
}
