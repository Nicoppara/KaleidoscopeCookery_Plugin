package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.file.*;
import java.util.*;
import net.kaleidoscope.lib.api.gui.MenuSchema;
import org.bukkit.Server;
import org.bukkit.plugin.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleGuiTest {
    @TempDir Path directory;
    @Test void layoutsAreModuleScopedAndRejectOverlappingSlots() throws Exception {
        Plugin plugin = mock(Plugin.class); Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server); when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        ModuleGui gui = new ModuleGui("cookery", directory, plugin, () -> true);
        gui.register(new MenuSchema("cookery:home", "食谱", 3, Map.of("recipes", List.of(10,11), "back", List.of(18))));
        Path path = directory.resolve("ui/menus/home.yml"); assertTrue(Files.exists(path));
        assertThrows(IllegalArgumentException.class, () -> gui.register(new MenuSchema("tavern:home", "Other", 3, Map.of())));
        Files.writeString(path, "title: test\nrows: 3\nroles:\n  recipes: [10,11]\n  back: [10]\n");
        assertThrows(IllegalArgumentException.class, gui::reload);
        gui.close();
    }
    @Test void closingGuiDropsActionsAndClosesInventoryOnThePlayerOwner() throws Exception {
        Plugin plugin=mock(Plugin.class);Server server=mock(Server.class);when(plugin.getServer()).thenReturn(server);when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        var player=mock(org.bukkit.entity.Player.class);var scheduler=mock(io.papermc.paper.threadedregions.scheduler.EntityScheduler.class);when(player.getScheduler()).thenReturn(scheduler);
        var inventory=mock(org.bukkit.inventory.Inventory.class);var view=mock(org.bukkit.inventory.InventoryView.class);when(view.getTopInventory()).thenReturn(inventory);
        when(player.openInventory(inventory)).thenReturn(view);when(player.getOpenInventory()).thenReturn(view);
        var callbacks=new java.util.ArrayDeque<Runnable>();
        when(scheduler.run(eq(plugin),any(),any())).thenAnswer(call->{java.util.function.Consumer<io.papermc.paper.threadedregions.scheduler.ScheduledTask> action=call.getArgument(1);callbacks.add(()->action.accept(mock(io.papermc.paper.threadedregions.scheduler.ScheduledTask.class)));return mock(io.papermc.paper.threadedregions.scheduler.ScheduledTask.class);});
        try(var bukkit=mockStatic(org.bukkit.Bukkit.class)){
            bukkit.when(()->org.bukkit.Bukkit.createInventory(any(org.bukkit.inventory.InventoryHolder.class),eq(9),any(net.kyori.adventure.text.Component.class))).thenReturn(inventory);
            bukkit.when(()->org.bukkit.Bukkit.isOwnedByCurrentRegion(player)).thenReturn(false);
            var gui=new ModuleGui("cookery",directory,plugin,()->true);gui.register(new MenuSchema("cookery:test","test",1,Map.of("button",List.of(0))));
            var window=gui.create("cookery:test",player,Map.of());window.item("button",0,null,click->fail("Closed GUI ran module callback"));window.open();
            clearInvocations(player);gui.close();verify(player,never()).getOpenInventory();assertEquals(1,callbacks.size());callbacks.remove().run();verify(player).closeInventory();
            window.open();verify(player,never()).openInventory(any(org.bukkit.inventory.Inventory.class));
        }
    }
}
