package net.kaleidoscope.cookery.block.behavior;

import net.kaleidoscope.cookery.block.entity.BambooTrayController;
import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;

public final class BambooTrayBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final BlockBehaviorFactory<BambooTrayBehavior> FACTORY = BambooTrayBehavior::new;
    public final Property<Boolean> stand;
    private int controllerId;

    private BambooTrayBehavior(BlockDefinition block, ConfigSection section) {
        super(block);
        stand = BlockBehaviorFactory.getProperty(section.path(), block, "stand", Boolean.class);
    }

    @Override
    public void initControllerId(int id) { controllerId = id; }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity tile) {
        return new BambooTrayController(tile);
    }

    public BambooTrayController controller(BlockEntity tile) {
        return tile == null ? null : tile.controller.get(BambooTrayController.class, controllerId);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var below = context.getLevel().getBlock(context.getClickedPos().relative(Direction.DOWN)).customBlockState();
        return state.with(stand, isTray(below));
    }

    @Override
    public Object updateShape(Object self, Object[] args) {
        if (DirectionUtils.fromNMSDirection(args[updateShape$direction]) != Direction.DOWN) return args[0];
        var state = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (!isTray(state)) return args[0];
        var below = BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        return state.with(stand, isTray(below)).customBlockState().minecraftState();
    }

    private boolean isTray(ImmutableBlockState state) {
        return state != null && state.owner().value() == blockDefinition;
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return context.getItem().isEmpty();
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = context.getPlayer();
        var world = context.getLevel();
        var pos = context.getClickedPos();
        if (player == null || context.getHand() != InteractionHand.MAIN_HAND || context.getClickedFace() != Direction.UP) {
            return InteractionResult.PASS;
        }
        var held = player.getItemInHand(context.getHand());
        if (held.id().equals(blockDefinition.id())) return InteractionResult.PASS;
        if (!InteractGuard.canInteract(player, world, pos)
                || !InteractGuard.canOpenContainer(player, new WorldPosition(world, pos.x(), pos.y(), pos.z()))) {
            return InteractionResult.FAIL;
        }
        var tray = controller(world.storageWorld().getBlockEntityAtIfLoaded(pos));
        if (tray == null) return InteractionResult.PASS;
        var hit = context.getClickedLocation();
        int slot = (hit.z() - pos.z() >= .5 ? 2 : 0) + (hit.x() - pos.x() >= .5 ? 1 : 0);
        if (held.isEmpty()) {
            var removed = tray.take(slot, player.isSecondaryUseActive());
            if (!removed.isEmpty()) InventoryUtils.giveOrHold(player, context.getHand(), removed);
        } else {
            InventoryUtils.shrinkHeld(player, held, tray.insert(slot, held));
        }
        player.swingHand(context.getHand());
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
