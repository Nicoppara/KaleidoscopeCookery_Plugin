package com.dirges.kaleidoscope.runtime.block;

import java.util.function.BiConsumer;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;
import java.util.logging.Logger;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.block.BlockFace;

public final class PlacementFacing {
    private PlacementFacing() {}

    static Direction opposite(BlockFace face) {
        return switch (face) {
            case NORTH -> Direction.SOUTH;
            case SOUTH -> Direction.NORTH;
            case WEST -> Direction.EAST;
            case EAST -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    // CE has written the block but has not charged the player yet. Orientation is cosmetic.
    public static <T extends BlockEntityController> void apply(Object[] args, Class<T> type,
            BiConsumer<T,Direction> setter, Logger logger) {
        if (args[3] == null) return;
        try {
            var pos = LocationUtils.fromBlockPos(args[1]);
            var world = LevelProxy.INSTANCE.getWorld(args[0]);
            if (!Bukkit.isOwnedByCurrentRegion(world,pos.x() >> 4,pos.z() >> 4)) return;
            var block = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos,true);
            if (block == null) return;
            var controller = block.controller.get(type,0);
            if (controller == null) return;
            var entity = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
            if (entity != null) setter.accept(controller,opposite(entity.getFacing()));
        } catch (RuntimeException | LinkageError failure) {
            logger.log(java.util.logging.Level.WARNING, "Could not orient " + type.getSimpleName(), failure);
        }
    }
}
