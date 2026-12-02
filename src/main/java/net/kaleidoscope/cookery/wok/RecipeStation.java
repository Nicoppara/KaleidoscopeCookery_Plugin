package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public interface RecipeStation {
    BlockEntity blockEntity();
    Location location();
    CookingRecipe selectedRecipe();
    CookingRecipe hintRecipe();
    default double hintForwardOffset() {
        return -.44;
    }

    int selectedCount(int slot);
    Key latestIngredientIn(int slot);
    int selectionRevision();
    boolean choose(Player viewer, int revision, CookingRecipe recipe);

    // 菜单点击可以排队，执行前核对原工位、距离和权限
    default String menuBlockReason(Player viewer) {
        BlockEntity entity = blockEntity();
        if (!viewer.isOnline() || entity.world.getBlockEntityAtIfLoaded(entity.pos) != entity) {
            return "menu-missing";
        }
        Location pot = location();
        Location at = viewer.getLocation();
        if (at.getWorld() != pot.getWorld()) {
            return "menu-too-far";
        }
        double x = at.getX() - pot.getX() - .5;
        double y = at.getY() - pot.getY() - .5;
        double z = at.getZ() - pot.getZ() - .5;
        if (x * x + y * y + z * z > 36) {
            return "menu-too-far";
        }
        return BukkitCraftEngine.instance().antiGriefProvider().test(viewer, Flag.INTERACT, pot) ? null : "menu-protected";
    }
}
