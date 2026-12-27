package com.dirges.kaleidoscope.runtime.block.behavior;

import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public final class WorkstationBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final AddonPlugin plugin;
    private final String station;
    private int controllerId;

    public WorkstationBehavior(BlockDefinition definition, AddonPlugin plugin, String station) {
        super(definition);
        this.plugin = plugin;
        this.station = station;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        Player player = (Player) context.getPlayer().platformPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return InteractionResult.FAIL;
        }
        org.bukkit.World world = (org.bukkit.World) context.getLevel().platformWorld();
        net.momirealms.craftengine.core.world.BlockPos pos = context.getClickedPos();
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(player) || !org.bukkit.Bukkit.isOwnedByCurrentRegion(new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, "shaker".equals(station) && player.getInventory().getItemInMainHand().isEmpty()
                ? net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_BLOCK : net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) {
            return InteractionResult.FAIL;
        }
        BlockEntity entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        if (entity == null) return InteractionResult.PASS;
        WorkstationController controller = entity.controller.get(WorkstationController.class, controllerId);
        if (controller == null) return InteractionResult.PASS;
        return controller.use(player);
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return plugin.createController(entity, station);
    }

    @Override
    public void initControllerId(int id) { controllerId = id; }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return context.getPlayer() != null && context.getPlayer().getItemInHand(InteractionHand.MAIN_HAND).isEmpty();
    }
}
