package com.dirges.kaleidoscope.end.excavation;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.end.bootstrap.KaleidoscopeEndPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

public final class DragonEggShellBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    public static final String ID = "kaleidoscope_end:dragon_egg_shell";
    private record PendingFacing(int x, int y, int z, Direction facing, long nanos) { }
    private static final ThreadLocal<PendingFacing> PENDING_FACING = new ThreadLocal<>();
    private final KaleidoscopeEndPlugin plugin;
    private final EndPlatform platform;

    @SuppressWarnings("unchecked")
    public DragonEggShellBehavior(BlockDefinition block, KaleidoscopeEndPlugin plugin, EndPlatform platform) {
        super(block, (Property<Boolean>) block.getProperty("waterlogged"));
        this.plugin = plugin;
        this.platform = platform;
    }

    @Override
    public void initControllerId(int id) {
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        PendingFacing pending = PENDING_FACING.get();
        Direction facing = null;
        if (pending != null) {
            long age = System.nanoTime() - pending.nanos();
            if (age < 1_000_000_000L && pending.x() == entity.pos.x() && pending.y() == entity.pos.y() && pending.z() == entity.pos.z()) {
                PENDING_FACING.remove();
                facing = pending.facing();
            } else if (age >= 1_000_000_000L) {
                PENDING_FACING.remove();
            }
        }
        return new DragonEggDisplayController(entity, this.plugin, this.platform, facing);
    }

    public static DragonEggDisplayController controller(Location at) {
        return RegionBlockAccess.interactive(at, DragonEggDisplayController.class);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        BlockPos pos = context.getClickedPos();
        PENDING_FACING.set(new PendingFacing(pos.x(), pos.y(), pos.z(), context.getHorizontalDirection().opposite(), System.nanoTime()));
        return super.updateStateForPlacement(context, state);
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return true;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!this.plugin.isEnabled() || context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        Player actor = (Player) context.getPlayer().platformPlayer();
        BlockPos pos = context.getClickedPos();
        Location at = new Location((World) context.getLevel().platformWorld(), pos.x(), pos.y(), pos.z());
        if (!ready(actor, at, state)) {
            return InteractionResult.FAIL;
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.INTERACT, at)
                || !BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.OPEN_CONTAINER, at)
                || !ready(actor, at, state)) {
            return InteractionResult.FAIL;
        }
        DragonEggDisplayController controller = controller(at);
        return controller != null && controller.interact(actor) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }

    private static boolean ready(Player actor, Location at, ImmutableBlockState state) {
        return Bukkit.isOwnedByCurrentRegion(actor)
                && Bukkit.isOwnedByCurrentRegion(at)
                && actor.isValid()
                && !actor.isDead()
                && actor.getWorld() == at.getWorld()
                && actor.getGameMode() != GameMode.SPECTATOR
                && CraftEngineBlocks.getCustomBlockState(at.getBlock()) == state;
    }

    @Override
    public Object playerWillDestroy(Object block, Object[] args) {
        BlockPos pos = LocationUtils.fromBlockPos(args[1]);
        Player actor = (Player) EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        Location at = new Location(actor.getWorld(), pos.x(), pos.y(), pos.z());
        DragonEggDisplayController controller = controller(at);
        if (controller != null) {
            controller.playerBreak(actor);
        }
        return super.playerWillDestroy(block, args);
    }
}
