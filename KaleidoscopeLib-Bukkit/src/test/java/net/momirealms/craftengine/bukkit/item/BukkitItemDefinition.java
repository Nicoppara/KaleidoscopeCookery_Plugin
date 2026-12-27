package net.momirealms.craftengine.bukkit.item;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import org.bukkit.inventory.ItemStack;
public class BukkitItemDefinition {
    public ItemStack buildBukkitItem() { CraftEngineItems.modernBuilds++; return Item.value; }
}
