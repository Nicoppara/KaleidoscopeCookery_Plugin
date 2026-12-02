package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.hint.HintService;
import net.kaleidoscope.cookery.menu.RecipeMenu;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.kaleidoscope.cookery.render.IngredientTicker;
import net.kaleidoscope.cookery.world.BlockSupport;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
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
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class StockpotBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key TYPE = Key.of("kaleidoscopecookery:stockpot");
    // 26.3 的 updateShape 参数携带下方位置与邻居状态
    private static final int NEIGHBOR_POS = 5;

    private final Plugin plugin;
    private final CookeryMessages messages;
    private final RecipeMenu menu;
    private final HintService hints;
    private final IngredientTicker ingredients;
    private final StockpotRecipes rules;
    private final StockpotTargets targets;
    private final Property<Direction> facing;
    private final Property<Boolean> lid;
    private final Property<Boolean> base;
    private int controllerId;

    private StockpotBehavior(Plugin plugin, CookeryMessages messages, RecipeMenu menu, HintService hints,
                             IngredientTicker ingredients, StockpotTargets targets, StockpotRecipes rules,
                             BlockDefinition block, String path) {
        super(block);
        this.plugin = plugin;
        this.messages = messages;
        this.menu = menu;
        this.hints = hints;
        this.ingredients = ingredients;
        this.targets = targets;
        this.rules = rules;
        facing = BlockBehaviorFactory.getProperty(path, block, "facing", Direction.class);
        lid = BlockBehaviorFactory.getProperty(path, block, "has_lid", Boolean.class);
        base = BlockBehaviorFactory.getProperty(path, block, "has_base", Boolean.class);
    }

    public static BlockBehaviorFactory<StockpotBehavior> factory(Plugin plugin, CookeryMessages messages,
            RecipeMenu menu, HintService hints, IngredientTicker ingredients, StockpotTargets targets, StockpotRecipes rules) {
        return (block, section) -> new StockpotBehavior(plugin, messages, menu, hints, ingredients, targets, rules, block,
                section.path());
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
                messages.actionBar(viewer, "menu-missing");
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
        boolean needsBase = !BlockSupport.hasSturdyTop(args[updateShape$level], args[NEIGHBOR_POS], args[updateShape$neighborState]);
        return custom.get(base) == needsBase ? state : custom.with(base, needsBase).customBlockState().minecraftState();
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld();
        Object below = LocationUtils.below(LocationUtils.toBlockPos(context.getClickedPos()));
        return state.with(base, !BlockSupport.hasSturdyTop(level, below, BlockGetterProxy.INSTANCE.getBlockState(level, below)));
    }

    @Override
    public void initControllerId(int id) {
        controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new StockpotController(entity, plugin, messages, menu, hints, ingredients, targets, rules, lid,
                entity.blockState.get(facing));
    }
}
