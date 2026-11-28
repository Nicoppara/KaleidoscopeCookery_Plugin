package net.kaleidoscope.cookery.stockpot;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.plugin.Plugin;

public final class StockpotBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final Plugin plugin;
    private int controllerId;

    private StockpotBehavior(Plugin plugin, BlockDefinition block) {
        super(block);
        this.plugin = plugin;
    }

    public static BlockBehaviorFactory<StockpotBehavior> factory(Plugin plugin) {
        return (block, section) -> new StockpotBehavior(plugin, block);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = context.getPlayer();
        if (!plugin.isEnabled() || player == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        var entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        var pot = entity == null ? null : entity.controller.get(StockpotController.class, controllerId);
        if (pot == null) {
            return InteractionResult.PASS;
        }
        return pot.useBucket(player) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }

    @Override
    public void initControllerId(int id) {
        controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new StockpotController(entity);
    }
}
