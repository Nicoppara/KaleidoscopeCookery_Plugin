package net.kaleidoscope.cookery.block.behavior;

import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorFactory;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;

public final class PickUpDrinkBehavior extends FurnitureBehaviorTemplate {
    public static final FurnitureBehaviorFactory<PickUpDrinkBehavior> FACTORY = PickUpDrinkBehavior::new;

    private PickUpDrinkBehavior(FurnitureDefinition furniture, ConfigSection config) {
        super(furniture);
    }

    @Override
    public FurnitureController createController(Furniture furniture) {
        return new FurnitureController(furniture) {
            @Override
            public InteractionResult useOnFurniture(FurnitureHitBox hitbox, InteractEntityContext context) {
                var player = context.getPlayer();
                if (context.getHand() != InteractionHand.MAIN_HAND
                        || !InteractGuard.canInteract(player, furniture.position())) return InteractionResult.PASS;
                var drink = InventoryUtils.createOrEmpty(furniture.config().id());
                if (drink.isEmpty()
                        || !CraftEngineFurniture.remove(furniture, player, false, false)) return InteractionResult.FAIL;
                InventoryUtils.giveOrHold(player, context.getHand(), drink);
                player.swingHand(context.getHand());
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        };
    }
}
