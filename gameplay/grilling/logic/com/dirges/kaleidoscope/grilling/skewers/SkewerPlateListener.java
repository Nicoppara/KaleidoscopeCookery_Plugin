package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.api.event.*;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

public final class SkewerPlateListener implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    public SkewerPlateListener(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; }
    public void hydrate(org.bukkit.entity.Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack item = player.getInventory().getItem(slot); if (!SkewerPlateData.plate(item)) continue;
            try { player.getInventory().setItem(slot, SkewerPlateData.write(item, SkewerPlateData.read(item, plugin), plugin)); }
            catch (IllegalArgumentException invalid) { plugin.getLogger().warning("Invalid packed plate retained for " + player.getUniqueId()); }
        }
    }
    @EventHandler public void join(PlayerJoinEvent event) { net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getPlayer()).run(plugin, task -> hydrate(event.getPlayer()), null); }
    @EventHandler public void reload(CraftEngineReloadEvent event) { for (var player : Bukkit.getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> hydrate(player), null); }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void place(CustomBlockAttemptPlaceEvent event) {
        if (event.customBlock().id().asString().equals(SkewerPlateData.ID) && (!Bukkit.isOwnedByCurrentRegion(event.player()) || !Bukkit.isOwnedByCurrentRegion(event.location())
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(event.player(), net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE, event.location()))) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void breaking(BlockBreakEvent event) {
        var block = event.getBlock(); var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || !state.owner().value().id().asString().equals(SkewerPlateData.ID)) return;
        var entity = BukkitAdaptor.adapt(block.getWorld()).storageWorld().getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()));
        var controller = entity == null ? null : entity.controller.get(SkewerPlateController.class, 0);
        if (controller != null) {
            controller.suppressDrops(!event.isDropItems() || event.getPlayer().getGameMode() == GameMode.CREATIVE);
            net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin, block.getLocation(), task -> controller.suppressDrops(false));
        }
    }
}
