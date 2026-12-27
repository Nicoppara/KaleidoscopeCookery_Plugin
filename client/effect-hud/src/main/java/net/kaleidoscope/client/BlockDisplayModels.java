package net.kaleidoscope.client;

import net.minecraft.resources.Identifier;
import java.util.Set;

/** Includes models selected by block controllers as well as CE configuration. */
final class BlockDisplayModels {
    private static final Set<String> KITCHEN = Set.of(
            "chopping_board", "kitchenware_racks", "fruit_basket", "bamboo_tray", "red_lantern",
            "teapot_stick", "teapot_base", "tea_coaster", "oil_pot_empty", "oil_pot",
            "pot", "pot_has_oil", "pot_base", "pot_base_has_oil", "stove", "stove_lit",
            "stockpot", "stockpot_chains", "stockpot_base", "stockpot_has_lid",
            "stockpot_chains_has_lid", "stockpot_base_has_lid", "stove_lava", "stove_water", "stove_finished",
            "kitchen_shelf", "kitchen_shelf_left", "kitchen_shelf_middle", "kitchen_shelf_right", "lantern_rope",
            "new_millstone", "new_millstone_stick", "new_millstone_stick2", "new_millstone_stone", "recipe_block", "empty_cup",
            "barley_tea", "biluochun", "butter_tea", "chinese_dianhong_tea", "chinese_hk_milk_tea",
            "flower_tea", "sakura_fubuki", "tieguanyin", "oolong_1", "oolong_2", "teapot_1", "teapot_2",
            "chinese_jar_close", "chinese_jar_open");
    private static final String[] HELPERS = {
            "enamel_basin_", "shawarma_spit_", "table_", "chili_crop_", "lettuce_crop_",
            "tomato_crop_", "rice_crop_", "chili_ristra_", "strung_mushrooms_",
            "scarecrow_", "tea_tree_", "chinese_eggplant_", "chinese_platter_", "trashcan_", "chair_carpet_",
            "candied_apple_skewer_", "candied_caterpillar_skewer_", "candied_chorus_fruit_skewer_",
            "candied_glow_berry_skewer_", "candied_golden_apple_skewer_", "candied_sweet_berry_skewer_"
    };

    private static final Set<String> MODULES = Set.of("kaleidoscopecookery", "kaleidoscope_chinesefood",
            "kaleidoscope_end", "kaleidoscope_nether", "kaleidoscope_grilling", "kaleidoscope_tavern",
            "kaleidoscope_world_liquor");
    private static final String[] MODULE_PREFIXES = MODULES.stream().map(id -> id + "/").toArray(String[]::new);

    private BlockDisplayModels() {}

    static boolean matches(Identifier model) {
        if (model == null) return false;
        String path = model.getPath();
        if (!model.getNamespace().equals("show")) {
            return MODULES.contains(model.getNamespace());
        }
        // All module-prefixed helpers belong to Kaleidoscope, including dynamically
        // selected models such as plant/trellis and plant/ice_grapevine_trellis.
        // Oil is handled separately and must keep its display until the mesh is ready.
        if (path.startsWith("kaleidoscope_grilling/world_oil/")) return false;
        if (path.indexOf('/') >= 0) {
            for (String prefix : MODULE_PREFIXES) if (path.startsWith(prefix)) return true;
            return false;
        }
        if (KITCHEN.contains(path)) return true;
        for (String prefix : HELPERS) if (path.startsWith(prefix)) return true;
        return false;
    }
}
