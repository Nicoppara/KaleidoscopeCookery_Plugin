package com.dirges.kaleidoscope.runtime.block.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;

/**
 * Compat backend for {@link com.dirges.kaleidoscope.runtime.block.NativeCropGrowth}.
 */
public final class NativeCropGrowthCompat {
    private NativeCropGrowthCompat() { }

    /** One reusable cursor per random tick. Never retain the returned position in a world cache. */
    public static Object cursor() {
        return new BlockPos.MutableBlockPos();
    }

    public static Object sample(Object level, Object cursor, int x, int y, int z) {
        var point = (BlockPos.MutableBlockPos) cursor;
        point.set(x, y, z);
        return ((net.minecraft.world.level.BlockGetter) level).getBlockState(point);
    }

    public static int nextInt(Object randomSource, int bound) {
        return ((RandomSource) randomSource).nextInt(bound);
    }

    public static boolean canSeeSky(Object level, Object pos) {
        return ((LevelReader) level).canSeeSky((BlockPos) pos);
    }
}
