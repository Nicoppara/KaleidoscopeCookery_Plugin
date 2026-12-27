package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldAccessor;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BarrelBehavior extends BukkitBlockBehavior implements EntityBlock {
    private record Structure(java.util.UUID world, BlockPos root) { }
    private static final Set<Structure> REMOVING = ConcurrentHashMap.newKeySet();
    private final KaleidoscopeTavernPlugin plugin;
    public BarrelBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin) { super(definition); this.plugin = plugin; }
    public static int layer(ImmutableBlockState state) { return com.dirges.kaleidoscope.tavern.cellar.BarrelStateLayout.layer(part(state)); }
    public static int index(ImmutableBlockState state) { return com.dirges.kaleidoscope.tavern.cellar.BarrelStateLayout.index(part(state)); }
    public static boolean compact(ImmutableBlockState state) { return state.getProperty("part") != null; }
    private static String part(ImmutableBlockState state) { return state.get(state.<String>getProperty("part")); }
    public static boolean formed(ImmutableBlockState state) { return com.dirges.kaleidoscope.tavern.cellar.BarrelStateLayout.formed(part(state)); }
    public static ImmutableBlockState lid(ImmutableBlockState state, boolean open) {
        return state.with(state.<String>getProperty("part"), open ? "root_open" : "root_closed");
    }
    public static boolean root(ImmutableBlockState state) { return layer(state) == 0 && index(state) == 4; }
    public static BlockPos origin(BlockPos pos, ImmutableBlockState state) { return pos.offset(1 - index(state) % 3, -layer(state), 1 - index(state) / 3); }
    public static boolean owned(World world, BlockPos pos) {
        return world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4) && Bukkit.isOwnedByCurrentRegion(new Location(world, pos.x(), pos.y(), pos.z()));
    }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return root(entity.blockState) ? new BarrelController(entity, plugin) : new BarrelPartController(entity, plugin);
    }
    @Override public boolean hasMultiState(ImmutableBlockState state) { return root(state) && formed(state); }
    @Override public boolean canPlaceMultiState(WorldAccessor accessor, BlockPos pos, ImmutableBlockState state) {
        if (pos.y() + 2 >= accessor.worldHeight().getMaxBuildHeight()) return false;
        for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            if (x == 0 && y == 0 && z == 0) continue;
            if (!accessor.getBlockState(pos.offset(x, y, z)).replaceable()) return false;
        }
        return true;
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        World world = (World) context.getLevel().platformWorld();
        Player player = context.getPlayer() == null ? null : (Player) context.getPlayer().platformPlayer();
        if (!compact(state) || CraftEngineBlocks.byId(net.momirealms.craftengine.core.util.Key.of("kaleidoscope_tavern:barrel_part"))==null) return null;
        BlockPos origin = context.getClickedPos();
        if (origin.y() + 2 >= world.getMaxHeight()) return null;
        for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            BlockPos pos = origin.offset(x, y, z);
            if (!owned(world, pos) || !context.getLevel().getBlock(pos).canBeReplaced(context)) return null;
            if (player != null && !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE, new Location(world, pos.x(), pos.y(), pos.z()))) return null;
        }
        return state.with(state.<Direction>getProperty("facing"),context.getHorizontalDirection().opposite()).with(state.<String>getProperty("part"),"root_open");
    }
    @Override public void placeMultiState(Object block, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        if (state == null || !hasMultiState(state)) return;
        BlockPos origin = LocationUtils.fromBlockPos(args[1]);
        var definition=CraftEngineBlocks.byId(net.momirealms.craftengine.core.util.Key.of("kaleidoscope_tavern:barrel_part"));
        if(definition==null)return;
        for (int y = 0; y < 3; y++) for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            if (y == 0 && row == 1 && col == 1) continue;
            var part=definition.defaultState().with(definition.defaultState().<String>getProperty("part"),com.dirges.kaleidoscope.tavern.cellar.BarrelStateLayout.part(y,row*3+col));
            LevelWriterProxy.INSTANCE.setBlock(args[0], LocationUtils.toBlockPos(origin.offset(col - 1, y, row - 1)), part.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL);
        }
    }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return InteractionResult.FAIL;
        World world = (World) context.getLevel().platformWorld();
        BlockPos pos = origin(context.getClickedPos(), state);
        if (!owned(world, pos) || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        BlockEntity entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        BarrelController controller = entity == null ? null : entity.controller.get(BarrelController.class, 0);
        if (controller == null) return InteractionResult.PASS;
        BlockPos clicked=context.getClickedPos();
        if (plugin.useExtension(player, controller, new Location(world,clicked.x(),clicked.y(),clicked.z())))
            return InteractionResult.SUCCESS_AND_CANCEL;
        controller.interactPart(player, layer(state), index(state));
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        // The source skips the barrel's status interaction when sneaking with the tap block item.
        // Let CE attempt ordinary item placement (including its own placement/protection checks).
        return !"kaleidoscope_tavern:tap".equals(Items.id((org.bukkit.inventory.ItemStack)context.getItem().platformItem()));
    }
    @Override public Object playerWillDestroy(Object block, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        if (state != null && formed(state)) {
            Player player = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
            removeOthers(LevelProxy.INSTANCE.getWorld(args[0]), LocationUtils.fromBlockPos(args[1]), state, player.getGameMode() != org.bukkit.GameMode.CREATIVE);
        }
        return args[2];
    }
    public void removeOthers(World world, BlockPos removed, ImmutableBlockState state, boolean drop) {
        BlockPos origin = origin(removed, state);
        Structure key = new Structure(world.getUID(), origin);
        if (!REMOVING.add(key)) return;
        Direction facing = state.get(state.<Direction>getProperty("facing"), Direction.NORTH);
        java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger(27);
        for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            BlockPos target = origin.offset(x, y, z);
            Runnable remove = () -> {
                try {
                    if (target.equals(removed) || !owned(world, target)) return;
                    org.bukkit.block.Block block = world.getBlockAt(target.x(), target.y(), target.z());
                    ImmutableBlockState current = CraftEngineBlocks.getCustomBlockState(block);
                    if (current == null || current.behavior().getFirst(BarrelBehavior.class)==null || !formed(current) || !origin(target, current).equals(origin)
                            || current.getProperty("facing")!=null&&current.get(current.<Direction>getProperty("facing"), Direction.NORTH) != facing&&root(state)) return;
                    CraftEngineBlocks.remove(block, null, false, drop && root(current), false);
                } finally { if (pending.decrementAndGet() == 0) REMOVING.remove(key); }
            };
            if (owned(world, target)) remove.run();
            else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, world, target.x() >> 4, target.z() >> 4, remove);
        }
    }
}
