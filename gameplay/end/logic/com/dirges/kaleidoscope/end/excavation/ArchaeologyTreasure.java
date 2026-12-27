package com.dirges.kaleidoscope.end.excavation;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.List;

/** Read-only view of CE archaeology equivalents of a native brushable block with a loot-table key. */
public final class ArchaeologyTreasure {
    private ArchaeologyTreasure() {}

    public static List<BlockPos> scan(World world, long chunkKey) {
        var pos = new ChunkPos(chunkKey);
        if (!Bukkit.isOwnedByCurrentRegion(world, pos.x, pos.z) || !world.isChunkLoaded(pos.x, pos.z)) return List.of();
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var chunk = storage == null ? null : storage.getChunkAtIfLoaded(chunkKey);
        if (chunk == null) return List.of();
        List<BlockPos> found = new ArrayList<>();
        for (var entity : chunk.blockEntities()) {
            if (entity.world != storage || !entity.isValid() || entity.controller == null
                    || entity.pos.x() >> 4 != pos.x || entity.pos.z() >> 4 != pos.z) continue;
            var archaeology = entity.controller.get(BrushableBlockController.class, 0);
            // The first accepted brush unpacks the table, even if it was empty or the dust later returns to zero.
            if (archaeology != null && !archaeology.rolled() && storage.getBlockStateAtIfLoaded(entity.pos) == entity.blockState) found.add(entity.pos);
        }
        return List.copyOf(found);
    }
}
