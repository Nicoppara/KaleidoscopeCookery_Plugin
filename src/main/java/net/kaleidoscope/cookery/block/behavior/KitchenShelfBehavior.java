package net.kaleidoscope.cookery.block.behavior;

import net.kaleidoscope.cookery.block.entity.KitchenShelfController;
import net.kaleidoscope.cookery.item.ItemKeys;
import net.kaleidoscope.cookery.item.RecipeBinder;
import net.kaleidoscope.cookery.item.ItemMatch;
import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.kaleidoscope.cookery.util.RecipeUtils;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;

import java.util.HashSet;
import java.util.Set;

public final class KitchenShelfBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final BlockBehaviorFactory<KitchenShelfBehavior> FACTORY = KitchenShelfBehavior::new;
    private static final Key SOUND = Key.of("minecraft:block.wood.hit");
    public final Property<Direction> facing;
    private final Property<Boolean> isolated;
    private final Property<Integer> part;
    private int controllerId;

    private KitchenShelfBehavior(BlockDefinition block, ConfigSection section) {
        super(block);
        facing = BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class);
        isolated = BlockBehaviorFactory.getProperty(section.path(), block, "isolated", Boolean.class);
        part = BlockBehaviorFactory.getProperty(section.path(), block, "part", Integer.class);
    }

    @Override
    public void initControllerId(int id) { controllerId = id; }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity block) {
        return new KitchenShelfController(block, facing);
    }

    public KitchenShelfController controller(BlockEntity block) {
        return block == null ? null : block.controller.get(KitchenShelfController.class, controllerId);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Player player = context.getPlayer();
        Direction front = context.getHorizontalDirection().opposite();
        state = state.with(facing, front)
                .with(isolated, player != null && player.isSecondaryUseActive());
        if (state.get(isolated)) return state.with(part, 0);
        BlockPos pos = context.getClickedPos();
        Direction right = front.clockWise();
        boolean joinsLeft = joins(context.getLevel(), pos.relative(right.opposite()), front);
        boolean joinsRight = joins(context.getLevel(), pos.relative(right), front);
        return state.with(part, (joinsLeft ? 2 : 0) + (joinsRight ? 1 : 0));
    }

    @Override
    public Object updateShape(Object self, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (state == null || state.owner().value() != blockDefinition || state.get(isolated)) return args[0];
        Direction front = state.get(facing);
        Direction change = DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        Direction right = front.clockWise();
        if (change.axis() != right.axis()) return args[0];
        int mask = change == right ? 1 : 2;
        var neighbor = BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        int current = state.get(part);
        return state.with(part, connects(neighbor, front) ? current | mask : current & ~mask).customBlockState().minecraftState();
    }

    private boolean joins(World world, BlockPos pos, Direction front) {
        return readable((org.bukkit.World) world.platformWorld(), pos) && connects(world.getBlock(pos).customBlockState(), front);
    }

    private boolean connects(ImmutableBlockState state, Direction front) {
        return state != null && state.owner().value() == blockDefinition && !state.get(isolated) && state.get(facing) == front;
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return !ItemMatch.is(context.getItem(), blockDefinition.id());
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        Player player = context.getPlayer();
        if (player == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        World world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Item hand = player.getItemInHand(context.getHand());
        if (ItemMatch.is(hand, blockDefinition.id())) return InteractionResult.PASS;
        if (!canAccess(player, world, pos)) return InteractionResult.FAIL;
        KitchenShelfController shelf = controller(world.storageWorld().getBlockEntityAtIfLoaded(pos));
        if (shelf == null) return InteractionResult.PASS;

        if (ItemMatch.is(hand, ItemKeys.RECIPE_ITEM_HAS_RECIPE) || ItemMatch.is(hand, ItemKeys.RECIPE_BINDER)) {
            var card = RecipeBinder.resolve(hand);
            if (card == null) return InteractionResult.SUCCESS_AND_CANCEL;
            Set<Key> ingredients = new HashSet<>(RecipeUtils.recordedIngredients(card));
            if (!ingredients.isEmpty()) {
                shelf.dispenseMatching(ingredients);
                if (!state.get(isolated)) {
                    Direction front = state.get(facing);
                    pickRow(player, world, pos, front, front.clockWise(), ingredients);
                    pickRow(player, world, pos, front, front.counterClockWise(), ingredients);
                }
            }
        } else if (hand.isEmpty()) {
            shelf.dispense(player.isSecondaryUseActive() ? shelf.count() : 1);
        } else {
            int inserted = shelf.insert(hand, player.isSecondaryUseActive() ? hand.count() : 1);
            InventoryUtils.shrinkHeld(player, hand, inserted);
        }
        player.sendActionBar(shelf.preview());
        player.swingHand(context.getHand());
        world.playBlockSound(Vec3d.atCenterOf(pos), SOUND, 0.6f, 1.0f);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    private void pickRow(Player player, World world, BlockPos start, Direction front, Direction step, Set<Key> needed) {
        org.bukkit.World bukkit = (org.bukkit.World) world.platformWorld();
        for (BlockPos p = start.relative(step); ; p = p.relative(step)) {
            if (!readable(bukkit, p)) return;
            BlockEntity block = world.storageWorld().getBlockEntityAtIfLoaded(p);
            if (block == null || !connects(block.blockState, front) || !canAccess(player, world, p)) return;
            KitchenShelfController shelf = controller(block);
            if (shelf == null) return;
            shelf.dispenseMatching(needed);
        }
    }

    public void pulse(BlockEntity source) {
        var level = source.world.world();
        org.bukkit.World world = (org.bukkit.World) level.platformWorld();
        java.util.List<KitchenShelfController> row = new java.util.ArrayList<>();
        row.add(controller(source));
        Direction front = source.blockState.get(facing);
        if (!source.blockState.get(isolated)) {
            for (Direction step : java.util.List.of(front.clockWise(), front.counterClockWise())) {
                for (BlockPos p = source.pos.relative(step); readable(world, p); p = p.relative(step)) {
                    var neighbor = source.world.getBlockEntityAtIfLoaded(p);
                    if (neighbor == null || !connects(neighbor.blockState, front)) break;
                    var block = world.getBlockAt(p.x(), p.y(), p.z());
                    if ((p.x() < source.pos.x() || p.z() < source.pos.z())
                            && (block.isBlockPowered() || block.isBlockIndirectlyPowered())) return;
                    row.add(controller(neighbor));
                }
            }
        }
        row.forEach(shelf -> shelf.dispense(1));
    }

    private static boolean readable(org.bukkit.World world, BlockPos pos) {
        return Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4) && world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4);
    }

    private static boolean canAccess(Player player, World world, BlockPos pos) {
        return InteractGuard.canInteract(player, world, pos)
                && InteractGuard.canOpenContainer(player, new WorldPosition(world, pos.x(), pos.y(), pos.z()));
    }
}
