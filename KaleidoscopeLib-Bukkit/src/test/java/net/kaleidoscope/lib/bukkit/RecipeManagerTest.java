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

    @Test void readOnlyRecipesCannotBeSelectedForEditing() {
        var preview = new RecipeMenuService.Entry("demo:preview", p -> null, p -> {}, null);
        var editable = new RecipeMenuService.Entry("demo:editable", p -> null, p -> {}, p -> {});
        assertEquals(List.of(editable), SharedRecipeMenus.editable(List.of(preview, editable)));
    }
}
