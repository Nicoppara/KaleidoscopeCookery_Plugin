package net.kaleidoscope.cookery.wok;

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
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.entity.Player;

public final class PotBehavior extends BukkitBlockBehavior implements EntityBlock {
    // Mojang 26.3 updateShape 的邻居坐标与 updateShape$neighborState 配对
    private static final int NEIGHBOR_POS = 5;

    private final CookeryPlugin plugin;
    private final WokRecipes rules;
    private final Property<Boolean> base;
    private final Property<Boolean> oil;
    private int controllerId;

    PotBehavior(CookeryPlugin plugin, BlockDefinition block, String path, WokRecipes rules) {
        super(block);
        this.plugin = plugin;
        this.rules = rules;
        this.base = BlockBehaviorFactory.getProperty(path, block, "has_base", Boolean.class);
        this.oil = BlockBehaviorFactory.getProperty(path, block, "has_oil", Boolean.class);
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
                plugin.menuNotice(player, "menu-missing");
            } else {
                plugin.openRecipeMenu(player, pot);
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
        return new PotController(entity, plugin, rules, oil);
    }
}
