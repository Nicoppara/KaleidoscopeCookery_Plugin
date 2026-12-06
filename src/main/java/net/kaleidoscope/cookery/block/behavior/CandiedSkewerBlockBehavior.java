package net.kaleidoscope.cookery.block.behavior;

import net.kaleidoscope.cookery.item.ItemMatch;
import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.Material;
import org.bukkit.Sound;

public final class CandiedSkewerBlockBehavior extends BukkitBlockBehavior {
    public static final BlockBehaviorFactory<CandiedSkewerBlockBehavior> FACTORY = CandiedSkewerBlockBehavior::new;
    private final Key skewer;
    private final boolean side;
    private final IntegerProperty count;
    private final Property<Direction> facing;

    private CandiedSkewerBlockBehavior(BlockDefinition block, ConfigSection section) {
        super(block);
        skewer = Key.of(section.getString("item"));
        side = section.getBoolean("side", false);
        count = (IntegerProperty) BlockBehaviorFactory.getProperty(section.path(), block, "count", Integer.class);
        facing = BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Direction face = context.getClickedFace();
        if (side ? face.axis() == Direction.Axis.Y : face != Direction.UP) return null;
        return state.with(facing, side ? face : context.getHorizontalDirection().opposite());
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return true;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = context.getPlayer();
        if (player == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var pos = context.getClickedPos();
        var world = context.getLevel();
        if (!InteractGuard.canInteract(player, world, pos)) return InteractionResult.FAIL;
        Item held = player.getItemInHand(context.getHand());
        boolean adding = ItemMatch.is(held, skewer);
        int size = state.get(count);
        if (adding && size >= count.max) return InteractionResult.FAIL;
        var bukkit = (org.bukkit.World) world.platformWorld();
        var block = bukkit.getBlockAt(pos.x(), pos.y(), pos.z());
        Item taken = adding ? Item.empty() : InventoryUtils.createOrEmpty(skewer, player);
        if (!adding && taken.isEmpty()) return InteractionResult.FAIL;
        if (!adding && size == 1) {
            if (!InteractGuard.canBreak(player, world, pos.x(), pos.y(), pos.z())) return InteractionResult.FAIL;
            block.setType(Material.AIR, true);
        } else {
            var next = state.with(count, adding ? size + 1 : size - 1);
            if (!LevelWriterProxy.INSTANCE.setBlock(world.minecraftWorld(), LocationUtils.toBlockPos(pos),
                    next.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL)) return InteractionResult.FAIL;
        }
        if (adding) InventoryUtils.shrinkHeld(player, held, 1);
        else if (held.isEmpty()) InventoryUtils.giveOrHold(player, context.getHand(), taken);
        else bukkit.dropItemNaturally(block.getLocation().add(0.5, 1, 0.5), ItemStackUtils.getBukkitStack(taken));
        bukkit.playSound(block.getLocation(), adding ? Sound.BLOCK_WOOD_PLACE : Sound.BLOCK_WOOD_BREAK, 0.8f, 1.0f);
        player.swingHand(context.getHand());
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
