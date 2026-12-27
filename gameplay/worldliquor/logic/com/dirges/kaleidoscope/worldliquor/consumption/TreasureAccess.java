package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import com.dirges.kaleidoscope.runtime.world.TreasureTargetRegistry;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import java.util.Set;

/** Inspect loot-table keys only; never ask for inventories or unpack a loot table. */
final class TreasureAccess {
    private TreasureAccess() { }

    static void collect(World world, int cx, int cz, BlockPos center, Set<BlockPos> targets) {
        // The scan already has a concurrent set shared by the region tasks.
        targets.addAll(WorldLiquorEffectBridge.INSTANCE.scanChunkLootBlocks(world, cx, cz, center));
        long key = ChunkPos.asLong(cx, cz);
        TreasureTargetRegistry.instance().forEach(world, key, pos -> {
            if ((pos.x() >> 4) == cx && (pos.z() >> 4) == cz && within(center, pos)) targets.add(pos);
        });
    }

    static boolean within(BlockPos player, BlockPos block) {
        return WorldLiquorRules.treasure(player, block);
    }

    static boolean cart(Entity entity) {
        return WorldLiquorEffectBridge.INSTANCE.isMinecartContainer(entity);
    }

    static boolean unopened(Entity entity) {
        return WorldLiquorEffectBridge.INSTANCE.isUnopenedMinecartContainer(entity);
    }
}
