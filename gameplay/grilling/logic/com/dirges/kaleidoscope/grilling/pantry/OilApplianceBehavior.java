package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

public final class OilApplianceBehavior extends BukkitBlockBehavior implements EntityBlock, WorldlyContainerHolder {
    private final KaleidoscopeGrillingPlugin plugin;
    private final String station;
    public OilApplianceBehavior(BlockDefinition block, KaleidoscopeGrillingPlugin plugin, String station) {
        super(block); this.plugin = plugin; this.station = station;
        if (!station.equals("big_vat") && !station.equals("oil_press")) throw new IllegalArgumentException("Unknown oil appliance");
    }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return plugin.createController(entity, station); }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return context.getPlayer() != null && context.getPlayer().getItemInHand(InteractionHand.MAIN_HAND).isEmpty()
                && context.getPlayer().getItemInHand(InteractionHand.OFF_HAND).isEmpty();
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        return station.equals("oil_press") ? state.with(state.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite()) : state;
    }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer() == null) return InteractionResult.FAIL;
        Player player = (Player) context.getPlayer().platformPlayer(); var pos = context.getClickedPos();
        Location location = new Location((World) context.getLevel().platformWorld(), pos.x(), pos.y(), pos.z());
        if (!Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(location) || player.getGameMode() == GameMode.SPECTATOR
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, location)) return InteractionResult.FAIL;
        EquipmentSlot hand = context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        if (station.equals("big_vat")) {
            var inventory=player.getInventory();
            // A transparent carrier generates both hand uses. Do not let a status-only empty main hand take the off-hand action.
            if(hand==EquipmentSlot.HAND&&inventory.getItemInMainHand().isEmpty()&&!inventory.getItemInOffHand().isEmpty())
                return InteractionResult.PASS;
            var vat = OilPressApi.controller(location, VatController.class); if (vat != null) vat.interact(player, hand);
        }
        else { var press = OilPressApi.controller(location, OilPressController.class); if (press != null) press.interact(player, hand); }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public Object getContainer(Object block, Object[] args) {
        if (!station.equals("oil_press")) return null;
        var pos = LocationUtils.fromBlockPos(args[2]);
        var press = OilPressApi.controller(new Location(LevelProxy.INSTANCE.getWorld(args[1]), pos.x(), pos.y(), pos.z()), OilPressController.class);
        return press == null ? null : press.container();
    }
}
