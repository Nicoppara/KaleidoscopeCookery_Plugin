package net.kaleidoscope.cookery.plugin;

import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorType;
import net.momirealms.craftengine.core.util.Key;
import net.kaleidoscope.cookery.block.behavior.MillstoneBehavior;
import net.kaleidoscope.cookery.block.behavior.RecipeDisplayBehavior;
import net.kaleidoscope.cookery.block.behavior.TrashCanBehavior;
import net.kaleidoscope.cookery.block.behavior.ScarecrowBehavior;
import net.kaleidoscope.cookery.block.behavior.ChairBehavior;
import net.kaleidoscope.cookery.block.behavior.LongBenchBehavior;
import net.kaleidoscope.cookery.block.behavior.PickUpDrinkBehavior;
import net.kaleidoscope.cookery.block.behavior.TeaBannerBehavior;

// 家具行为注册
public final class FurnitureBehaviors {
    public static FurnitureBehaviorType<MillstoneBehavior> MILLSTONE;
    public static FurnitureBehaviorType<RecipeDisplayBehavior> RECIPE_FURNITURE;
    public static FurnitureBehaviorType<TrashCanBehavior> TRASH_CAN;
    public static FurnitureBehaviorType<ScarecrowBehavior> SCARECROW;
    public static FurnitureBehaviorType<ChairBehavior> CHAIR;
    public static FurnitureBehaviorType<PickUpDrinkBehavior> PICK_UP_DRINK;

    public static FurnitureBehaviorType<LongBenchBehavior> LONG_BENCH;
    public static FurnitureBehaviorType<TeaBannerBehavior> TEA_BANNER;

    private FurnitureBehaviors() {}

    public static void register() {
        if (LONG_BENCH == null) {
            LONG_BENCH = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:long_bench"), LongBenchBehavior.FACTORY);
        }
        if (TEA_BANNER == null) {
            TEA_BANNER = RegistryUtils.registerFurnitureBehavior(
                    Key.of("kaleidoscopecookery:tea_banner"), TeaBannerBehavior.FACTORY);
        }
        if (PICK_UP_DRINK == null) {
            PICK_UP_DRINK = RegistryUtils.registerFurnitureBehavior(Key.of("kaleidoscopecookery:pick_up_drink"),
                    PickUpDrinkBehavior.FACTORY);
        }
        if (RECIPE_FURNITURE == null) {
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
