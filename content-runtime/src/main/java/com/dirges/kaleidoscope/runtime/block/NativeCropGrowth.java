package com.dirges.kaleidoscope.runtime.block;

import com.dirges.kaleidoscope.runtime.block.compat.NativeCropGrowthCompat;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.Vec3iProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.StateDefinitionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.StateHolderProxy;
import org.bukkit.Bukkit;
import org.bukkit.World;

/**
 * Vanilla soil/crowding crop growth logic restricted to loaded cells on the current Folia region.
 */
public final class NativeCropGrowth {

    private NativeCropGrowth() { }

    public static int growthBound(float soilBonus, boolean eastWest, boolean northSouth, boolean diagonal) {
        float speed = 1.0f + soilBonus;
        if ((eastWest && northSouth) || diagonal) {
            speed /= 2.0f;
        }
        return (int) (25.0f / speed) + 1;
    }

    public static void randomTick(BlockDefinition definition, IntegerProperty age, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (state == null || state.owner().value() != definition || state.get(age) >= age.max
                || CropBlockBehavior.getRawBrightness(args[1], args[2]) < 9) {
            return;
        }
        int x = Vec3iProxy.INSTANCE.getX(args[2]);
        int y = Vec3iProxy.INSTANCE.getY(args[2]);
        int z = Vec3iProxy.INSTANCE.getZ(args[2]);
        World world = LevelProxy.INSTANCE.getWorld(args[1]);
        for (int cx = (x - 1) >> 4; cx <= ((x + 1) >> 4); cx++) {
            for (int cz = (z - 1) >> 4; cz <= ((z + 1) >> 4); cz++) {
                if (!world.isChunkLoaded(cx, cz) || !Bukkit.isOwnedByCurrentRegion(world, cx, cz)) {
                    return;
                }
            }
        }
        float soilBonus = 0.0f;
        boolean ew = false;
        boolean ns = false;
        boolean diagonal = false;
        Object sample = NativeCropGrowthCompat.cursor();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Object soil = NativeCropGrowthCompat.sample(args[1], sample, x + dx, y - 1, z + dz);
                if (BlockStateUtils.getBlockOwner(soil) == Soil.FARMLAND) {
                    int moisture = StateHolderProxy.INSTANCE.<Integer>getValue(soil, Soil.MOISTURE);
                    soilBonus += (moisture > 0 ? 3.0f : 1.0f) / ((dx == 0 && dz == 0) ? 1.0f : 4.0f);
                }
                // Once the crowding penalty is certain, only the soil samples still matter.
                if ((dx == 0 && dz == 0) || diagonal || (ew && ns)) continue;
                ImmutableBlockState neighbor = BlockStateUtils.getNullableCustomBlockState(
                        NativeCropGrowthCompat.sample(args[1], sample, x + dx, y, z + dz));
                if (neighbor == null || neighbor.owner().value() != definition) {
                    continue;
                }
                if (dz == 0) {
                    ew = true;
                } else if (dx == 0) {
                    ns = true;
                } else {
                    diagonal = true;
                }
            }
        }
        int bound = growthBound(soilBonus, ew, ns, diagonal);
        if (NativeCropGrowthCompat.nextInt(args[3], bound) == 0) {
            CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(
                    args[1], args[2],
                    state.with(age, state.get(age) + 1).customBlockState().minecraftState(),
                    UpdateFlags.UPDATE_CLIENTS);
        }
    }

    public static boolean canSeeSky(Object level, Object pos) {
        return NativeCropGrowthCompat.canSeeSky(level, pos);
    }

    private static final class Soil {
        private static final Object FARMLAND = RegistryUtils.getRegistryValue(
                BuiltInRegistriesProxy.BLOCK, KeyUtils.toIdentifier(Key.of("minecraft:farmland")));
        private static final Object MOISTURE = StateDefinitionProxy.INSTANCE.getProperty(
                BlockProxy.INSTANCE.getStateDefinition(FARMLAND), "moisture");
    }
}
