package net.kaleidoscope.cookery.stockpot;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.kaleidoscope.cookery.wok.CookeryPlugin;
import org.bukkit.entity.Player;

public final class StockpotBehavior extends BukkitBlockBehavior implements EntityBlock {
    // 26.3 的 updateShape 参数携带下方位置与邻居状态
    private static final int NEIGHBOR_POS = 5;

    private final CookeryPlugin plugin;
    private final StockpotRecipes rules;
    private final StockpotTargets targets;
    private final Property<Direction> facing;
    private final Property<Boolean> lid;
    private final Property<Boolean> base;
    private int controllerId;

    private StockpotBehavior(CookeryPlugin plugin, StockpotTargets targets, StockpotRecipes rules, BlockDefinition block, String path) {
        super(block);
        this.plugin = plugin;
        this.targets = targets;
        this.rules = rules;
        facing = BlockBehaviorFactory.getProperty(path, block, "facing", Direction.class);
        lid = BlockBehaviorFactory.getProperty(path, block, "has_lid", Boolean.class);
        base = BlockBehaviorFactory.getProperty(path, block, "has_base", Boolean.class);
    }

    public static BlockBehaviorFactory<StockpotBehavior> factory(CookeryPlugin plugin, StockpotTargets targets, StockpotRecipes rules) {
        return (block, section) -> new StockpotBehavior(plugin, targets, rules, block, section.path());
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return true;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = context.getPlayer();
        if (!plugin.isEnabled() || player == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        var entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        var pot = entity == null ? null : entity.controller.get(StockpotController.class, controllerId);
        if (context.isSecondaryUseActive()) {
            Player viewer = (Player) player.platformPlayer();
            if (pot == null) {
                plugin.menuNotice(viewer, "menu-missing");
            } else {
                pot.openMenu(viewer);
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (pot == null) {
            return InteractionResult.PASS;
        }
        return pot.useTarget(player, false, context.getItem()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }

    @Override
    public Object updateShape(Object block, Object[] args) {
        Object state = args[0];
        if (args[updateShape$direction] != DirectionProxy.DOWN) {
            return state;
        }
        var custom = BlockStateUtils.getNullableCustomBlockState(state);
        if (custom == null || custom.isEmpty()) {
            return state;
        }
        boolean needsBase = needsBase(args[updateShape$level], args[NEIGHBOR_POS], args[updateShape$neighborState]);
        return custom.get(base) == needsBase ? state : custom.with(base, needsBase).customBlockState().minecraftState();
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld();
        Object below = LocationUtils.below(LocationUtils.toBlockPos(context.getClickedPos()));
        return state.with(base, needsBase(level, below, BlockGetterProxy.INSTANCE.getBlockState(level, below)));
    }

    private static boolean needsBase(Object level, Object below, Object state) {
        return !BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(
                state, level, below, DirectionProxy.UP, SupportTypeProxy.FULL);
    }

    @Override
    public void initControllerId(int id) {
        controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new StockpotController(entity, plugin, targets, rules, lid, entity.blockState.get(facing));
    }
}
