package com.dirges.kaleidoscope.grilling.generation;

import com.dirges.kaleidoscope.runtime.world.compat.NativeWorldgen;
import java.util.Map;
import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;

/** CraftEngine feature registry and region safeguards for pepper tree placement. */
final class PepperGenerationAccess {
    private PepperGenerationAccess() {}

    static boolean area(Object level, int x, int z) {
        if (!NativeWorldgen.serverLevel(level)) return true;
        var world = LevelProxy.INSTANCE.getWorld(level);
        for (int cx = (x - 1) >> 4; cx <= ((x + 1) >> 4); cx++) {
            for (int cz = (z - 1) >> 4; cz <= ((z + 1) >> 4); cz++) {
                if (!world.isChunkLoaded(cx, cz) || !Bukkit.isOwnedByCurrentRegion(world, cx, cz)) return false;
            }
        }
        return true;
    }

    static Object placed(Key id, int rarity, int depth, String heightmap, Key biomeTag) {
        var configured = BukkitWorldManager.instance().configuredFeatureHolderById(id);
        return NativePepperTypes.placed(id.asString(), configured, rarity, depth, heightmap, biomeTag.asString());
    }

    static Object registeredPlaced(Key id) {
        var holder = BukkitWorldManager.instance().placedFeatureHolderById(id);
        return holder == null ? null : HolderProxy.INSTANCE.value(holder);
    }

    static boolean tracked(Object level, int x, int y, int z, Map<Long, Object[]> chunks) {
        long key = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL);
        Object[] sections = chunks.get(key);
        if (sections == null) {
            sections = NativeWorldgen.loadedSections(level, x, z);
            if (sections == null) return false;
            chunks.put(key, sections);
        }
        int index = NativeWorldgen.sectionIndex(level, y);
        return index >= 0 && index < sections.length && WorldStorageInjector.isSectionInjected(sections[index]);
    }
}
