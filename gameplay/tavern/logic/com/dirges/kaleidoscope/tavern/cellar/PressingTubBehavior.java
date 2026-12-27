package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

public final class PressingTubBehavior extends WaterloggedBlockBehavior implements EntityBlock, PrioritizedFallOnHandler, WorldlyContainerHolder {
    private final KaleidoscopeTavernPlugin plugin;
    @SuppressWarnings("unchecked")
    public PressingTubBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin) { super(definition, (Property<Boolean>) definition.getProperty("waterlogged")); this.plugin = plugin; }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new PressingTubController(entity, plugin); }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var next = super.updateStateForPlacement(context, state);
        Direction face = context.getClickedFace();
        boolean tilted = face != Direction.UP && face != Direction.DOWN;
        return next.with(next.<Boolean>getProperty("tilt"), tilted).with(next.<Direction>getProperty("facing"), tilted ? face : context.getHorizontalDirection().opposite());
    }
    static PressingTubController controller(org.bukkit.World world, BlockPos pos) {
        if (!Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4)) return null;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos);
        return entity == null ? null : entity.controller.get(PressingTubController.class, 0);
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer() == null) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var world = (org.bukkit.World) context.getLevel().platformWorld(); var pos = context.getClickedPos();
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        var controller = controller(world, pos);
        var hand = context.getHand() == InteractionHand.MAIN_HAND ? org.bukkit.inventory.EquipmentSlot.HAND : org.bukkit.inventory.EquipmentSlot.OFF_HAND;
        return controller != null && controller.interact(player, hand) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }
    @Override public void fallOn(Object block, Object[] args) {
        var entity = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        var world = LevelProxy.INSTANCE.getWorld(args[0]); var pos = LocationUtils.fromBlockPos(args[2]);
        if (plugin.isEnabled() && entity instanceof LivingEntity living && Bukkit.isOwnedByCurrentRegion(living)) {
            boolean permitted = !(living instanceof Player player) || com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()));
            var controller = permitted ? controller(world, pos) : null;
            if (controller != null && controller.press(((Number) args[4]).doubleValue())) return;
        }
        super.fallOn(block, args);
    }
    @Override public Object getContainer(Object block, Object[] args) {
        var controller = controller(LevelProxy.INSTANCE.getWorld(args[1]), LocationUtils.fromBlockPos(args[2]));
        return controller == null ? null : controller.container();
    }
    @Override public boolean hasAnalogOutputSignal(Object block, Object[] args) { return true; }
    @Override public int getAnalogOutputSignal(Object block, Object[] args) {
        var controller = controller(LevelProxy.INSTANCE.getWorld(args[1]), LocationUtils.fromBlockPos(args[2]));
        // Upstream returns raw mB (125..1000). Keep its saturated wire output within native redstone's 0..15 range.
        return controller == null ? 0 : Math.min(15, controller.fluidAmount());
    }
    @Override public Object pickupBlock(Object block, Object[] args) {
        Object water = super.pickupBlock(block, args);
        if (!ItemStackProxy.INSTANCE.isEmpty(water)) return water;
        Object level = args[1];
        // Paper tests an empty bucket using a dummy LevelAccessor before the real action.
        // Preserve vanilla waterlogging simulation above; the stored juice is only for a real server pickup.
        if (!ServerLevelProxy.CLASS.isInstance(level)) return ItemStackProxy.EMPTY;
        var controller = controller(LevelProxy.INSTANCE.getWorld(level), LocationUtils.fromBlockPos(args[2]));
        return controller == null ? ItemStackProxy.EMPTY : controller.takeBucket().minecraftItem();
    }
    @Override public Object playerWillDestroy(Object block, Object[] args) {
        Player player = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if (player.getGameMode() == GameMode.CREATIVE) {
            var controller = controller(LevelProxy.INSTANCE.getWorld(args[0]), LocationUtils.fromBlockPos(args[1]));
            if (controller != null) controller.suppressDrops(true);
        }
        return args[2];
    }
}
