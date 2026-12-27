package net.momirealms.craftengine.core.item;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;
/** Public API fixture only; never included in a published JAR. */
public final class Item {
    public static ItemStack value;
    public static boolean fail;
    public static Item byId(Key key) { if (fail) throw new IllegalStateException("CE failed"); return value == null ? null : new Item(); }
    public boolean isEmpty() { return false; }
    public ItemStack platformItem() { return value; }
}
