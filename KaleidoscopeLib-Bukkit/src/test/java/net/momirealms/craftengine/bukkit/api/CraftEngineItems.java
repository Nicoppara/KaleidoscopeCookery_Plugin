package net.momirealms.craftengine.bukkit.api;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;
import java.util.Map;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.bukkit.item.BukkitItemDefinition;
public final class CraftEngineItems {
    public static Map<Key, Object> catalog = Map.of();
    public static int modernBuilds, legacyBuilds;
    public static Key getCustomItemId(ItemStack stack) { return Key.of("test:food"); }
    public static Map<Key, Object> loadedItems() { return catalog; }
    public static BukkitItemDefinition byId(Key key) {
        if (Item.fail) throw new IllegalStateException("CE failed");
        return Item.value == null ? null : new BukkitItemDefinition();
    }
}
