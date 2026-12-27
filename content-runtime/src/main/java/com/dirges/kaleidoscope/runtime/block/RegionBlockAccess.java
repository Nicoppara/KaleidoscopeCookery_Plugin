package com.dirges.kaleidoscope.runtime.block;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** Region-local CE lookups. Callers are responsible for gameplay and protection checks. */
public final class RegionBlockAccess {
    private RegionBlockAccess() { }

    public static boolean owned(Location at) {
        return at != null && at.isWorldLoaded() && owned(at.getWorld(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    public static BlockPos pos(Location at) {
        return new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    public static Location location(World world, BlockPos pos) {
        return new Location(world, pos.x(), pos.y(), pos.z());
    }

    public static boolean owned(World world, BlockPos pos) {
        return pos != null && owned(world, pos.x(), pos.y(), pos.z());
    }

    public static boolean ownedChunk(World world, int x, int z) {
        return world != null && Bukkit.isOwnedByCurrentRegion(world, x, z) && world.isChunkLoaded(x, z);
    }

    private static boolean owned(World world, int x, int y, int z) {
        return ownedChunk(world, x >> 4, z >> 4) && y >= world.getMinHeight() && y < world.getMaxHeight();
    }

    /** A Bukkit chunk can exist before its CE storage has been attached. */
    public static boolean stored(Location at) {
        if (at == null || !at.isWorldLoaded()) return false;
        World world = at.getWorld();
        int x = at.getBlockX(), z = at.getBlockZ();
        if (!owned(world, x, at.getBlockY(), z)) return false;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        return storage != null && storage.getChunkAtIfLoaded(x >> 4, z >> 4) != null;
    }

    /** Metadata only: safe for published neighbor views, not a permit to read foreign blocks. */
    public static boolean activated(CEWorld level, BlockPos pos) {
        var chunk = level == null ? null : level.getChunkAtIfLoaded(pos);
        return chunk != null && chunk.isActivated();
    }

    /** Never instantiate an entity while inspecting an unrelated block. */
    public static <T> T existing(World world, BlockPos pos, Class<T> type) {
        return existing(world, pos, type, 0);
    }

    public static <T> T existing(World world, BlockPos pos, Class<T> type, int index) {
        return lookup(world, pos, type, index, false);
    }

    /** CE may lazily create a controller for an already loaded interactive block. */
    public static <T> T interactive(Location at, Class<T> type) {
        if (at == null || !at.isWorldLoaded()) return null;
        return interactive(at.getWorld(), pos(at), type);
    }

    public static <T> T interactive(World world, BlockPos pos, Class<T> type) {
        return lookup(world, pos, type, 0, true);
    }

    private static <T> T lookup(World world, BlockPos pos, Class<T> type, int index, boolean create) {
        if (!owned(world, pos)) return null;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        BlockEntity entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos, create);
        return entity == null || !entity.isValid() ? null : entity.controller.get(type, index);
    }
}
