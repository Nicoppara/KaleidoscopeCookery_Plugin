package net.kaleidoscope.cookery.chopping;

import net.kaleidoscope.cookery.wok.CookeryPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.entity.Player;

public final class ChoppingBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final CookeryPlugin plugin;
    private final ChoppingAssets assets;
    private final Property<Direction> facing;
    private int controllerId;

    private ChoppingBehavior(CookeryPlugin plugin, ChoppingAssets assets, BlockDefinition block, String path) {
        super(block);
        this.plugin = plugin;
        this.assets = assets;
        facing = BlockBehaviorFactory.getProperty(path, block, "facing", Direction.class);
    }

    public static BlockBehaviorFactory<ChoppingBehavior> factory(CookeryPlugin plugin, ChoppingAssets assets) {
        return (block, config) -> new ChoppingBehavior(plugin, assets, block, config.path());
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = context.getPlayer();
        if (!plugin.isEnabled() || player == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        var entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        var board = entity == null ? null : entity.controller.get(ChoppingController.class, controllerId);
        if (board == null || !BukkitCraftEngine.instance().antiGriefProvider().test(
                (Player) player.platformPlayer(), Flag.INTERACT, board.location())) {
            return InteractionResult.PASS;
        }
        return board.use(player, context.getItem()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }

    @Override
    public void initControllerId(int id) {
        controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new ChoppingController(entity, assets, entity.blockState.get(facing));
    }
}
