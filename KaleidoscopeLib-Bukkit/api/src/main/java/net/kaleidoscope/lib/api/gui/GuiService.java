package net.kaleidoscope.lib.api.gui;

import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** Registered layouts are module-owned; all window operations execute on the viewer's entity thread. */
public interface GuiService {
    AutoCloseable register(MenuSchema schema);
    void reload();
    GuiWindow create(String menuId, Player viewer, Map<String, ?> values);
    void close(Player player);
    Component render(String template, Map<String, ?> values);
}
