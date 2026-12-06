package net.kaleidoscope.cookery.item.behavior;

import net.kaleidoscope.cookery.util.InteractGuard;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviorFactory;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;

public final class CandiedSkewerItemBehavior extends ItemBehavior {
    public static final ItemBehaviorFactory<CandiedSkewerItemBehavior> FACTORY =
            (pack, path, id, section) -> new CandiedSkewerItemBehavior(id);
    private final BlockItemBehavior upright;
    private final BlockItemBehavior side;

    private CandiedSkewerItemBehavior(Key item) {
        upright = new BlockItemBehavior(Key.of(item.namespace(), item.value() + "_upright"));
        side = new BlockItemBehavior(Key.of(item.namespace(), item.value() + "_side"));
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || context.getHand() != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        var world = context.getLevel();
        Direction face = context.getClickedFace();
        if (face == Direction.DOWN || !InteractGuard.canPlace(player, world, new BlockPlaceContext(context).getClickedPos())) {
            return InteractionResult.FAIL;
        }
        return (face == Direction.UP ? upright : side).useOnBlock(context);
    }
}
