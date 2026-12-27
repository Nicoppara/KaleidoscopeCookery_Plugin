package com.dirges.kaleidoscope.tavern.lighting;

import net.momirealms.craftengine.bukkit.api.event.*;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import org.bukkit.*;
import org.bukkit.event.*;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import org.bukkit.persistence.PersistentDataType;

public final class StringLightsEvents implements Listener {
    private final GameplayNativeBridge gameplay = NativeGameplay.bridge();

    @EventHandler(priority = EventPriority.MONITOR)
    public void removed(EntityRemoveFromWorldEvent event) {
        if (!(event.getEntity() instanceof org.bukkit.entity.ItemDisplay) || !Bukkit.isOwnedByCurrentRegion(event.getEntity())) return;
        if (!StringLightsController.ownsAnchor(event.getEntity())) return;
        String id = event.getEntity().getPersistentDataContainer().get(BukkitFurnitureManager.FURNITURE_KEY, PersistentDataType.STRING);
        if (id == null || !StringLightRules.light(id)) return;
        // RemovalReason is set before this event; unloads and dimension transfers must retain the real lamp block.
        if (!gameplay.wasDestroyed(event.getEntity())) return;
        var location = event.getEntity().getLocation();
        var controller = StringLightsController.at(location);
        if (controller == null) StringLightsController.cleanupUnlinked(location);
        else if (controller.represents(event.getEntity().getUniqueId())) controller.metadataRemoved();
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(FurniturePlaceEvent event) {
        var controller = event.furniture().controller.get(StringLightsController.class, 0);
        if (controller == null) return;
        try { if (!controller.stage(event.player())) event.setCancelled(true); }
        catch (RuntimeException invalid) { event.setCancelled(true); Bukkit.getLogger().log(java.util.logging.Level.SEVERE, "Cannot place tavern light anchor", invalid); }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breaking(FurnitureBreakEvent event) {
        var controller = event.furniture().controller.get(StringLightsController.class, 0);
        if (controller == null) return;
        if (!controller.owned() || !Bukkit.isOwnedByCurrentRegion(event.player()) || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(event.player(), net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK, controller.anchor())) event.setCancelled(true);
        if (!Boolean.TRUE.equals(event.location().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))) event.setDropItems(false);
    }
}
