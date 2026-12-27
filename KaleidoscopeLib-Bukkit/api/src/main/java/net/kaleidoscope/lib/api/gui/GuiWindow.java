package net.kaleidoscope.lib.api.gui;

import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/** Display-only menu. Real inventory transactions remain owned by gameplay code. */
public interface GuiWindow {
    record Click(Player player, ClickType type) { }
    GuiWindow item(String role, int index, ItemStack icon, Consumer<Click> action);
    default GuiWindow item(String role, ItemStack icon, Consumer<Click> action) { return item(role, 0, icon, action); }
    int capacity(String role);
    void open();
    void close();
}
