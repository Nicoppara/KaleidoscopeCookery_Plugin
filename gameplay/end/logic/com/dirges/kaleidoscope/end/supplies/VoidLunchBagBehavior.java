package com.dirges.kaleidoscope.end.supplies;

import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.Nullable;

/** CraftEngine item behavior for kaleidoscope_end:void_lunch_bag right-click eating/drinking. */
public final class VoidLunchBagBehavior extends ItemBehavior {
    private final VoidLunchBagEating eating;

    public VoidLunchBagBehavior(VoidLunchBagEating eating) {
        this.eating = eating;
    }

    @Override
    public InteractionResult use(World world, @Nullable Player player, InteractionHand hand) {
        if (player == null) {
            return InteractionResult.PASS;
        }
        org.bukkit.entity.Player bukkitPlayer = (org.bukkit.entity.Player) player.platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(bukkitPlayer) || !bukkitPlayer.isValid() || bukkitPlayer.isDead()) {
            return InteractionResult.FAIL;
        }
        Item bag = player.getItemInHand(hand);
        if (!VoidBagStorage.isBag(bag)) {
            return InteractionResult.PASS;
        }
        if (this.eating.begin(player, hand, bag)) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        return InteractionResult.FAIL;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context) {
        return use(context.getLevel(), context.getPlayer(), context.getHand());
    }
}
