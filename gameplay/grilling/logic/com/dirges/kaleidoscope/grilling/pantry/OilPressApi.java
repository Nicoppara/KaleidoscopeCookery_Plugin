package com.dirges.kaleidoscope.grilling.pantry;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;

/** Call from the location's Folia region; unloaded blocks are never loaded by the API. */
public final class OilPressApi {
    public enum InspectionResult { NOT_WAITING, WAITING, COMPLETED }
    private OilPressApi() { }
    public static int requiredProgress() { return OilPressProcess.REQUIRED; }
    public static boolean addProgress(Location location, int amount) {
        if (amount <= 0) return false;
        var press = controller(location, OilPressController.class);
        return press != null && press.addProgress(amount);
    }

    public static InspectionResult inspectForContainer(Location location) {
        var press = controller(location, OilPressController.class);
        if (press == null) return InspectionResult.NOT_WAITING;
        return press.inspectForContainer();
    }

    public static <T extends BlockEntityController> T controller(Location location, Class<T> type) {
        if (location == null || !location.isWorldLoaded()) return null;
        return controller(location.getWorld(),
                new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()), type);
    }

    public static <T extends BlockEntityController> T controller(org.bukkit.World world, BlockPos pos, Class<T> type) {
        int cx = pos.x() >> 4, cz = pos.z() >> 4;
        if (!Bukkit.isOwnedByCurrentRegion(world, cx, cz)) return null;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        if (storage == null) return null;
        var entity = storage.getBlockEntityAtIfLoaded(pos);
        if (entity == null || !entity.isValid()) return null;
        return entity.controller.get(type, 0);
    }
}
