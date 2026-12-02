package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.hint.HintService;
import net.kaleidoscope.cookery.menu.RecipeMenu;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.kaleidoscope.cookery.world.BlockSupport;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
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
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class PotBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key TYPE = Key.of("kaleidoscopecookery:cooking_pot");
    // Mojang 26.3 updateShape 的邻居坐标与 updateShape$neighborState 配对
    private static final int NEIGHBOR_POS = 5;

    private final Plugin plugin;
    private final CookeryMessages messages;
    private final RecipeMenu menu;
    private final HintService hints;
    private final WokRecipes rules;
    private final Property<Boolean> base;
    private final Property<Boolean> oil;
    private int controllerId;

    private PotBehavior(Plugin plugin, CookeryMessages messages, RecipeMenu menu, HintService hints,
                        WokRecipes rules, BlockDefinition block, String path) {
        super(block);
        this.plugin = plugin;
        this.messages = messages;
        this.menu = menu;
        this.hints = hints;
        this.rules = rules;
        this.base = BlockBehaviorFactory.getProperty(path, block, "has_base", Boolean.class);
        this.oil = BlockBehaviorFactory.getProperty(path, block, "has_oil", Boolean.class);
    }

    public static BlockBehaviorFactory<PotBehavior> factory(Plugin plugin, CookeryMessages messages,
                                                             RecipeMenu menu, HintService hints, WokRecipes rules) {
        return (block, section) -> new PotBehavior(plugin, messages, menu, hints, rules, block, section.path());
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return true;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getHand() != InteractionHand.MAIN_HAND ||
                context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        BlockEntity entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        PotController pot = entity == null ? null : entity.controller.get(PotController.class, controllerId);
        Player player = (Player) context.getPlayer().platformPlayer();
        if (context.isSecondaryUseActive()) {
            if (pot == null) {
                messages.actionBar(player, "menu-missing");
            } else {
                menu.open(player, pot);
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (pot == null) {
            return InteractionResult.PASS;
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, pot.location())) {
            return InteractionResult.PASS;
        }
        return pot.interact(context.getPlayer(), context.getItem()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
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
        // CE 26.3 的 updateShape 参数已经带下方坐标和状态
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
        return new PotController(entity, plugin, messages, hints, rules, oil);
    }
}
