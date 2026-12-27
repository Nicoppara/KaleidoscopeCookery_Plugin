package com.dirges.kaleidoscope.runtime.world.compat;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import com.dirges.kaleidoscope.runtime.world.SourceFeatureDecoration;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.bukkit.world.gen.ConditionalFeature;
import net.momirealms.craftengine.bukkit.world.gen.CraftEngineFeatures;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;

/**
 * Multi-version (1.21.1-26.3) native implementation backing {@link SourceFeatureDecoration}.
 */
public final class SourceFeatureDecorationCompat implements AutoCloseable, Runnable {
    private record ResolvedProfile(SourceFeatureDecoration.Profile source, int step) { }

    private final WorldDecorationHooks hook;
    private final List<ResolvedProfile> profiles;
    private volatile boolean closed;
    private volatile Object[][] published;

    public SourceFeatureDecorationCompat(ClassLoader loader, List<SourceFeatureDecoration.Profile> profiles) {
        List<ResolvedProfile> resolved = new ArrayList<>(profiles.size());
        for (SourceFeatureDecoration.Profile profile : profiles) {
            int ordinal = GenerationStep.Decoration.valueOf(profile.decorationStepName()).ordinal();
            resolved.add(new ResolvedProfile(profile, ordinal));
        }
        this.profiles = List.copyOf(resolved);
        this.published = new Object[][] {new Object[resolved.size()], new Object[resolved.size()]};
        this.hook = new WorldDecorationHooks(loader, this::resolve, this::decorate);
    }

    @Override
    public void run() {
        if (this.closed) {
            return;
        }
        Object[] next = new Object[this.profiles.size()];
        for (int i = 0; i < next.length; i++) {
            next[i] = registered(this.profiles.get(i).source());
        }
        this.published = new Object[][] {next, this.published[0]};
    }

    private static Object registered(SourceFeatureDecoration.Profile profile) {
        Object holder = BukkitWorldManager.instance().placedFeatureHolderById(profile.key());
        return holder == null ? null : HolderProxy.INSTANCE.value(holder);
    }

    private Object[] resolve(Object raw) {
        if (this.closed) {
            return null;
        }
        CraftEngineFeatures view = (CraftEngineFeatures) raw;
        if (view.features.isEmpty()) {
            return null;
        }
        Object[][] known = this.published;
        Object[] current = known[0];
        Object[] older = known[1];
        Object[] placed = null;
        ConditionalFeature[] conditions = null;
        for (int i = 0; i < this.profiles.size(); i++) {
            Object live = registered(this.profiles.get(i).source());
            for (ConditionalFeature entry : view.features) {
                if (entry.feature != live && entry.feature != current[i] && entry.feature != older[i]) {
                    continue;
                }
                if (placed == null) {
                    placed = new Object[this.profiles.size()];
                    conditions = new ConditionalFeature[this.profiles.size()];
                }
                placed[i] = entry.feature;
                conditions[i] = entry;
                break;
            }
        }
        return placed == null ? null : new Object[] {placed, conditions};
    }

    @SuppressWarnings("unchecked")
    private void decorate(Object[] args) {
        int step = (int) args[6];
        boolean relevant = false;
        for (ResolvedProfile profile : this.profiles) {
            if (profile.step() == step) {
                relevant = true;
                break;
            }
        }
        if (!relevant) {
            return;
        }
        List<FeatureSorter.StepFeatureData> featuresByStep = (List<FeatureSorter.StepFeatureData>) args[2];
        Set<?> biomes = (Set<?>) args[7];
        Object[] plan = (Object[]) args[8];
        ConditionalFeature[] conditions = (ConditionalFeature[]) plan[1];
        WorldGenLevel level = (WorldGenLevel) args[0];
        BlockPos origin = (BlockPos) args[1];
        WorldgenRandom random = (WorldgenRandom) args[3];
        Object placerOrGenerator = args[4];
        long chunkSeed = (long) args[5];
        boolean labeled = false;
        try {
            List<PlacedFeature> nativeFeatures = step < featuresByStep.size()
                    ? featuresByStep.get(step).features()
                    : List.of();
            for (int i = 0; i < conditions.length; i++) {
                ConditionalFeature entry = conditions[i];
                ResolvedProfile profile = this.profiles.get(i);
                if (entry == null || profile.step() != step
                        || nativeFeatures.contains(entry.feature) || !hasBiome(entry, biomes)) {
                    continue;
                }
                PlacedFeature placedFeature = (PlacedFeature) entry.feature;
                NativeWorldgen.seed(level, placedFeature, random, origin, chunkSeed, nativeFeatures.size() + profile.source().slot(), step);
                level.setCurrentlyGenerating(profile.source().label());
                labeled = true;
                NativeGameplay.bridge().placeFeature(level, placerOrGenerator, placedFeature, random, origin);
            }
        } finally {
            if (labeled) {
                level.setCurrentlyGenerating(null);
            }
        }
    }

    private static boolean hasBiome(ConditionalFeature entry, Set<?> biomes) {
        for (Object holder : biomes) {
            if (entry.isAllowedBiome(Key.of(HolderProxy.INSTANCE.getRegisteredName(holder)))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void close() {
        this.closed = true;
        this.hook.close();
    }
}
