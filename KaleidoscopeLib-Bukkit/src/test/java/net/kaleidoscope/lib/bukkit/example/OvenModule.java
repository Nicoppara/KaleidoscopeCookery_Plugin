package net.kaleidoscope.lib.bukkit.example;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.kaleidoscope.lib.api.KaleidoscopeModule;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.recipe.RecipeMenuService;
import net.kaleidoscope.lib.api.recipe.RecipeResultEditor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionDefault;

/** Example module with one in-memory recipe. Production modules should persist edits. */
public final class OvenModule implements KaleidoscopeModule {
    private record Recipe(Material result) {}
    private final AtomicReference<Recipe> dough = new AtomicReference<>(new Recipe(Material.BREAD));
    private final List<String> outputs = List.of("BREAD", "COOKIE");

    @Override public void onEnable(ModuleContext context) {
        String category = context.id() + ":oven";
        context.registerPermission("oven.recipes.read", PermissionDefault.TRUE);
        context.registerPermission("oven.recipes.edit", PermissionDefault.OP);
        var editor = new RecipeResultEditor(context);
        context.recipeMenus().register(new RecipeMenuService.Category(category, "烤箱",
                "oven.recipes.read", "oven.recipes.edit", player -> {
            var snapshot = dough.get();
            return List.of(new RecipeMenuService.Entry("dough", p -> new ItemStack(snapshot.result()),
                    p -> p.sendMessage("WHEAT → " + snapshot.result()),
                    p -> editor.open(p, category, "dough", snapshot.result().name(), outputs,
                            name -> new ItemStack(Material.valueOf(name)), () -> dough.get() == snapshot,
                            choice -> commit(snapshot, choice))));
        }, Material.FURNACE));
    }

    private void commit(Recipe snapshot, Optional<String> choice) {
        String name = choice.orElse("BREAD");
        if (!outputs.contains(name)) throw new IllegalArgumentException(name);
        if (!dough.compareAndSet(snapshot, new Recipe(Material.valueOf(name))))
            throw new IllegalStateException("Recipe changed");
    }

    public Material result() { return dough.get().result(); }
}
