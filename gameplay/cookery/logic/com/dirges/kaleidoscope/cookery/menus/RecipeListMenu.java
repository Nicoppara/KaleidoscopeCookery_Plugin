package com.dirges.kaleidoscope.cookery.menus;

import com.dirges.kaleidoscope.cookery.menus.navigation.RecipeMenuHooks;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;

/** Stable kitchen entry point; presentation is provided by the shared module GUI. */
public final class RecipeListMenu {
    private RecipeListMenu() { }
    public static void open(org.bukkit.entity.Player player, ApplianceType appliance, boolean editing) {
        if (!RecipeMenuHooks.instance().dispatchList(player, appliance, editing)) {
            SharedKitchenMenus.openList(player, appliance, editing);
        }
    }
}
