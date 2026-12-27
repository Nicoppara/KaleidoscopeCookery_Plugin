package net.kaleidoscope.lib.bukkit;

import java.util.List;
import net.kaleidoscope.lib.api.recipe.RecipeMenuService;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecipeManagerTest {
    @Test void permissionsAreIndependentAndUnregistrationRemovesAccess() throws Exception {
        Player player = mock(Player.class);
        var menus = new SharedRecipeMenus(null);
        var category = new RecipeMenuService.Category("demo:recipes", "Demo", "demo.read", "demo.edit", p -> List.of());
        var registration = menus.register("demo", category, () -> true);
        when(player.hasPermission("demo.read")).thenReturn(true);
        assertTrue(menus.canBrowse(player, "demo:recipes"));
        assertFalse(menus.canEdit(player));
        when(player.hasPermission("demo.edit")).thenReturn(true);
        assertTrue(menus.canEdit(player));
        registration.close();
        assertFalse(menus.canEdit(player));
        assertFalse(menus.canBrowse(player, "demo:recipes"));
    }

    @Test void customModuleCanSupplyItsOwnEditorAndRevokeIt() throws Exception {
        Player player = mock(Player.class);
        var menus = new SharedRecipeMenus(null);
        var edits = new java.util.concurrent.atomic.AtomicInteger();
        var category = RecipeMenuService.Category.direct("demo:oven", "Oven", "demo.read", "demo.write",
                org.bukkit.Material.FURNACE, (p, editing) -> { if (editing) edits.incrementAndGet(); });
        assertThrows(IllegalArgumentException.class, () -> menus.register("other", category, () -> true));
        var registration = menus.register("demo", category, () -> true);
        assertFalse(menus.canEdit(player, category.id()));
        menus.open(player, category.id(), true);
        assertEquals(0, edits.get());
        when(player.hasPermission("demo.write")).thenReturn(true);
        menus.open(player, category.id(), true);
        assertEquals(1, edits.get());
        registration.close();
        assertFalse(menus.canEdit(player, category.id()));
    }

    @Test void externalModuleRegistersARecipeAndReusesTheResultEditor() {
        var context = mock(net.kaleidoscope.lib.api.ModuleContext.class);
        var gui = mock(net.kaleidoscope.lib.api.gui.GuiService.class);
        var service = mock(RecipeMenuService.class);
        when(context.id()).thenReturn("demo");
        when(context.active()).thenReturn(true);
        when(context.gui()).thenReturn(gui);
        when(context.recipeMenus()).thenReturn(service);
        var module = new net.kaleidoscope.lib.bukkit.example.OvenModule();
        module.onEnable(context);
        var category = org.mockito.ArgumentCaptor.forClass(RecipeMenuService.Category.class);
        verify(service).register(category.capture());
        assertEquals("demo:oven", category.getValue().id());
        Player player = mock(Player.class);
        var recipe = category.getValue().entries().apply(player).getFirst();
        recipe.browse().accept(player);
        verify(player).sendMessage("WHEAT → BREAD");
        recipe.edit().accept(player);
        verify(service).canEdit(player, "demo:oven");
        verify(gui, never()).create(anyString(), any(), any());
        when(service.canEdit(player, "demo:oven")).thenReturn(true);
        var window = mock(net.kaleidoscope.lib.api.gui.GuiWindow.class);
        when(gui.create(eq("demo:result_editor"), eq(player), any())).thenReturn(window);
        var scheduler = mock(net.kaleidoscope.lib.api.scheduler.ModuleScheduler.class);
        when(context.scheduler()).thenReturn(scheduler);
        when(context.logger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
        when(scheduler.async(any())).thenAnswer(call -> {
            call.getArgument(0, Runnable.class).run();
            return null;
        });
        var buttons = new java.util.HashMap<String, java.util.function.Consumer<net.kaleidoscope.lib.api.gui.GuiWindow.Click>>();
        when(window.item(anyString(), any(), any())).thenAnswer(call -> {
            buttons.put(call.getArgument(0), call.getArgument(2));
            return window;
        });
        try (var items = mockConstruction(org.bukkit.inventory.ItemStack.class, (stack, creation) -> {
            when(stack.getType()).thenReturn((org.bukkit.Material) creation.arguments().getFirst());
            when(stack.clone()).thenReturn(stack);
        })) {
            recipe.edit().accept(player);
            buttons.get("next").accept(null);
            buttons.get("save").accept(null);
            assertEquals(org.bukkit.Material.COOKIE, module.result());
            recipe.edit().accept(player);
            verify(player).sendMessage("配方已更新，请重新打开管理菜单。");
            category.getValue().entries().apply(player).getFirst().edit().accept(player);
            buttons.get("reset").accept(null);
            assertEquals(org.bukkit.Material.BREAD, module.result());
        }
    }

    @Test void editorRejectsForeignCategories() {
        var context = mock(net.kaleidoscope.lib.api.ModuleContext.class);
        when(context.id()).thenReturn("demo");
        when(context.gui()).thenReturn(mock(net.kaleidoscope.lib.api.gui.GuiService.class));
        var player = mock(Player.class);
        var editor = new net.kaleidoscope.lib.api.recipe.RecipeResultEditor(context);
        assertThrows(IllegalArgumentException.class, () -> editor.open(player, "foreign:oven", "dough",
                "BREAD", List.of("BREAD"), id -> null, () -> true, choice -> fail()));
    }

    @Test void readOnlyRecipesCannotBeSelectedForEditing() {
        var preview = new RecipeMenuService.Entry("demo:preview", p -> null, p -> {}, null);
        var editable = new RecipeMenuService.Entry("demo:editable", p -> null, p -> {}, p -> {});
        assertEquals(List.of(editable), SharedRecipeMenus.editable(List.of(preview, editable)));
    }
}
