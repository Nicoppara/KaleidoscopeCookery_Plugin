package com.dirges.kaleidoscope.cookery.bootstrap;

import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorType;
import net.momirealms.craftengine.core.util.Key;
import com.dirges.kaleidoscope.cookery.stations.milling.MillstoneBehavior;
import com.dirges.kaleidoscope.cookery.stations.RecipeDisplayBehavior;
import com.dirges.kaleidoscope.cookery.furnishing.TrashCanBehavior;
import com.dirges.kaleidoscope.cookery.furnishing.ScarecrowBehavior;
import com.dirges.kaleidoscope.cookery.furnishing.ChairBehavior;

// 家具行为注册
public final class FurnitureBehaviors {
    public static FurnitureBehaviorType<MillstoneBehavior> MILLSTONE;
    public static FurnitureBehaviorType<RecipeDisplayBehavior> RECIPE_FURNITURE;
    public static FurnitureBehaviorType<TrashCanBehavior> TRASH_CAN;
    public static FurnitureBehaviorType<ScarecrowBehavior> SCARECROW;
    public static FurnitureBehaviorType<ChairBehavior> CHAIR;

    private FurnitureBehaviors() {}

    public static void register() {
        if (RECIPE_FURNITURE == null) {
            RegistryUtils.registerFurnitureBehavior(Key.of("kaleidoscopecookery:serving"),
                    com.dirges.kaleidoscope.cookery.dining.ServingController::template);
            RegistryUtils.registerFurnitureBehavior(Key.of("kaleidoscopecookery:lantern_anchor"),
                    (def, section) -> com.dirges.kaleidoscope.cookery.stations.LanternLinks.template(def));
            RegistryUtils.registerFurnitureBehavior(Key.of("kaleidoscopecookery:skewer_group"),
                    (def, section) -> com.dirges.kaleidoscope.runtime.block.entity.render.StackFurniture.template(def,
                            com.dirges.kaleidoscope.cookery.dining.SkewerItemBehavior.Group::new));
            RECIPE_FURNITURE = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:recipe_furniture"),
                    RecipeDisplayBehavior.FACTORY
            );
        }
        if (MILLSTONE == null) {
            MILLSTONE = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:millstone"),
                    MillstoneBehavior.FACTORY
            );
        }
        if (TRASH_CAN == null) {
            TRASH_CAN = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:trashcan"),
                    TrashCanBehavior.FACTORY
            );
        }
        if (SCARECROW == null) {
            SCARECROW = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:scarecrow"),
                    ScarecrowBehavior.FACTORY
            );
        }
        if (CHAIR == null) {
            CHAIR = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:chair"),
                    ChairBehavior.FACTORY
            );
        }
    }
}
