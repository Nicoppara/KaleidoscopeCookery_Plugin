package com.dirges.kaleidoscope.tavern.mixology;

import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import org.bukkit.Location;
import org.bukkit.block.BlockState;
import java.util.List;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;

/** Empty containers place normally; filled drinks place while sneaking and otherwise remain drinkable. */
public final class DrinkItemBehavior extends BlockItemBehavior {
    private final boolean drinkable;
    public DrinkItemBehavior(Key block, boolean drinkable) { super(block); this.drinkable = drinkable; }
    // CE may roll back a tentative placement after firing either place event.
    @Override protected boolean placeBlock(Location location, ImmutableBlockState state, List<BlockState> revertStates) {
        return DrinkController.placePending(location, state);
    }
    @Override public InteractionResult useOnBlock(UseOnContext context) {
        if (context.getPlayer() == null) return super.useOnBlock(context);
        var storage = context.getLevel().storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(context.getClickedPos(), false);
        var controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        var actor = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
        var hand = context.getHand() == InteractionHand.MAIN_HAND
                ? org.bukkit.inventory.EquipmentSlot.HAND : org.bukkit.inventory.EquipmentSlot.OFF_HAND;
        var held = actor.getInventory().getItem(hand);
        // Match the upstream order: a matching bottle first joins the existing group.
        if (controller != null && controller.add(held.clone())) {
            if (actor.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                held.setAmount(held.getAmount() - 1);
                actor.getInventory().setItem(hand, held.getAmount() == 0 ? null : held);
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (!drinkable || context.isSecondaryUseActive()) return super.useOnBlock(context);
        actor.startUsingItem(hand);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
