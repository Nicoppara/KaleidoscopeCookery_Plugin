package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockAttemptPlaceEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;

public final class OilApplianceListener implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    public OilApplianceListener(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void place(CustomBlockAttemptPlaceEvent event) {
        String id = event.customBlock().id().asString();
        if (!id.equals(VatData.ID) && !id.equals("kaleidoscope_grilling:oil_press")) return;
        if (!Bukkit.isOwnedByCurrentRegion(event.player()) || !Bukkit.isOwnedByCurrentRegion(event.location())
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(event.player(), net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE, event.location())) event.setCancelled(true);
    }
    // After the custom block-use changes the hand, a transparent carrier can send a vanilla bucket
    // use too. Never let that second use place or pick up fluid through the vat face.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void emptyBucket(PlayerBucketEmptyEvent event){
        if(usesVat(event.getPlayer(),event.getBlockClicked().getLocation()))event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void fillBucket(PlayerBucketFillEvent event){
        if(usesVat(event.getPlayer(),event.getBlockClicked().getLocation()))event.setCancelled(true);
    }
    private boolean usesVat(org.bukkit.entity.Player player,Location clicked){
        return plugin.isEnabled()&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.isOwnedByCurrentRegion(clicked)
                &&player.getWorld()==clicked.getWorld()&&!player.isSneaking()&&OilPressApi.controller(clicked,VatController.class)!=null;
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void breaking(BlockBreakEvent event) {
        var location = event.getBlock().getLocation();
        boolean suppress = !event.isDropItems() || event.getPlayer().getGameMode() == GameMode.CREATIVE;
        var vat = OilPressApi.controller(location, VatController.class);
        var press = OilPressApi.controller(location, OilPressController.class);
        if (vat != null) {
            var state=CraftEngineBlocks.getCustomBlockState(event.getBlock());
            // The portable vat is produced by its controller, outside the normal CE loot table.
            // Apply the same native tool check before that controller can return a filled item.
            vat.suppressDrops(suppress||state==null||!BlockStateUtils.isCorrectTool(state,ItemStackUtils.wrap(event.getPlayer().getInventory().getItemInMainHand())));
            net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin, location, task -> vat.suppressDrops(false));
        }
        if (press != null) { press.suppressDrops(suppress); net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin, location, task -> press.suppressDrops(false)); }
    }
}
