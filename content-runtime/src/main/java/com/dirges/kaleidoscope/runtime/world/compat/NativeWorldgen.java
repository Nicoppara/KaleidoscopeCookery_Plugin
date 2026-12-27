package com.dirges.kaleidoscope.runtime.world.compat;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Paper world generation operations shared by native decoration and module callbacks. */
public final class NativeWorldgen {
    private NativeWorldgen() {}

    public static void seed(Object world, Object feature, Object random, Object origin,
                            long population, int index, int step) {
        var level = (WorldGenLevel) world;
        var placed = (PlacedFeature) feature;
        var rng = (WorldgenRandom) random;
        var pos = (BlockPos) origin;
        // Paper consults this holder-specific override after computing the chunk population seed.
        long override = level.getMinecraftWorld().paperConfig().featureSeeds.features.getLong(placed.feature());
        long seed = override == -1L ? population : rng.setDecorationSeed(override, pos.getX(), pos.getZ());
        rng.setFeatureSeed(seed, index, step);
    }

    public static int vegetationStep() {
        return GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
    }

    public static List<?> features(Object step) {
        return ((FeatureSorter.StepFeatureData) step).features();
    }

    public static boolean serverLevel(Object world) {
        return world instanceof ServerLevel;
    }

    public static boolean readable(Object world, Object position, int x, int z) {
        var level = (WorldGenLevel) world;
        return !level.isOutsideBuildHeight((BlockPos) position) && level.hasChunk(x >> 4, z >> 4);
    }

    public static boolean writable(Object world, Object position) {
        return ((WorldGenLevel) world).ensureCanWrite((BlockPos) position);
    }

    public static Object[] loadedSections(Object world, int x, int z) {
        var chunk = ((WorldGenLevel) world).getChunk(x >> 4, z >> 4, ChunkStatus.EMPTY, false);
        return chunk == null ? null : chunk.getSections();
    }

    public static int sectionIndex(Object world, int y) {
        return ((WorldGenLevel) world).getSectionIndex(y);
    }

    public static boolean blockEntity(Object state) {
        return ((BlockState) state).hasBlockEntity();
    }

    public static void generating(Object world, Supplier<String> label) {
        ((WorldGenLevel) world).setCurrentlyGenerating(label);
    }
}
