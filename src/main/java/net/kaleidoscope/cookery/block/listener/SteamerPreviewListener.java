package net.kaleidoscope.cookery.block.listener;

import net.kaleidoscope.cookery.block.behavior.SteamerBehavior;
import net.kaleidoscope.cookery.block.entity.SteamerController;
import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.adventure.text.JoinConfiguration;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.Plugin;

public final class SteamerPreviewListener implements Listener {
    private static final int REACH = 5;
    private final Plugin plugin;

    public SteamerPreviewListener(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getOnlinePlayers().forEach(this::track);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        track(event.getPlayer());
    }

    private void track(Player player) {
        player.getScheduler().runAtFixedRate(plugin, task -> {
            SteamerController steamer = target(player);
            if (steamer == null) return;
            var contents = steamer.previewLines();
            var message = contents.isEmpty() ? Component.translatable("kaleidoscopecookery.steamer.empty")
                    : Component.join(JoinConfiguration.separator(Component.text(" · ")), contents);
            BukkitAdaptor.adapt(player).sendActionBar(message);
        }, null, 10, 15);
    }

    // Sneak + swap is independent of the steamer's lid, food and stacking interactions.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        Player viewer = event.getPlayer();
        if (!viewer.isSneaking()) return;
        var player = BukkitAdaptor.adapt(viewer);
        var held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (held.isEmpty() || !(held.id().equals(SteamerController.BASKET) || held.id().equals(SteamerController.PACKED))) return;
        SteamerController steamer = target(viewer);
        if (steamer == null) return;
        event.setCancelled(true);
        var result = steamer.exchangeBasket(held, player);
        if (result.isEmpty()) {
            player.sendActionBar(Component.translatable("kaleidoscopecookery.steamer.exchange_hint"));
        } else if (held.count() == 1) {
            player.setItemInHand(InteractionHand.MAIN_HAND, result);
        } else {
            held.shrink(1);
            InventoryUtils.give(player, result);
        }
    }

    private static SteamerController target(Player player) {
        var world = player.getWorld();
        var eye = player.getEyeLocation();
        var end = eye.clone().add(eye.getDirection().multiply(REACH));
        int firstX = Math.min(eye.getBlockX(), end.getBlockX()) >> 4;
        int lastX = Math.max(eye.getBlockX(), end.getBlockX()) >> 4;
        int firstZ = Math.min(eye.getBlockZ(), end.getBlockZ()) >> 4;
        int lastZ = Math.max(eye.getBlockZ(), end.getBlockZ()) >> 4;
        for (int x = firstX; x <= lastX; x++) {
            for (int z = firstZ; z <= lastZ; z++) {
                if (!Bukkit.isOwnedByCurrentRegion(world, x, z) || !world.isChunkLoaded(x, z)) return null;
            }
        }
        var hit = player.getTargetBlockExact(REACH, FluidCollisionMode.NEVER);
        if (hit == null) return null;
        var state = CraftEngineBlocks.getCustomBlockState(hit);
        var behavior = state == null ? null : state.behavior().getFirst(SteamerBehavior.class);
        if (behavior == null) return null;
        var level = BukkitAdaptor.adapt(world);
        var pos = new BlockPos(hit.getX(), hit.getY(), hit.getZ());
        var viewer = BukkitAdaptor.adapt(player);
        if (!InteractGuard.canInteract(viewer, level, pos)
                || !InteractGuard.canOpenContainer(viewer, new WorldPosition(level, pos.x(), pos.y(), pos.z()))) return null;
        var block = level.storageWorld().getBlockEntityAtIfLoaded(pos);
        return block == null ? null : block.controller.get(SteamerController.class, behavior.getControllerId());
    }
}
