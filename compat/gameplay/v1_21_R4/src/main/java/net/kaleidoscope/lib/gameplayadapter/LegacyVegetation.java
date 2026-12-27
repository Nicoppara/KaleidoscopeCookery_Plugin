package net.kaleidoscope.lib.gameplayadapter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.function.BiFunction;
import net.kaleidoscope.lib.api.nativebridge.NativeContentService;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.feature.*;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.*;

final class LegacyVegetation implements NativeContentService.VegetationFeature {
    private record Profile(String profile) implements FeatureConfiguration { }
    private static final Codec<Profile> CODEC=Codec.STRING.fieldOf("profile").xmap(Profile::new,Profile::profile).codec();
    private volatile BiFunction<String,Object[],Boolean> callback;
    private final Feature<Profile> feature;
    private final PlacementModifierType<Filter> filterType;
    LegacyVegetation(String namespace,String name,BiFunction<String,Object[],Boolean> callback){
        this.callback=callback;
        feature=new Feature<>(CODEC){public boolean place(FeaturePlaceContext<Profile> context){var action=LegacyVegetation.this.callback;return action!=null&&Boolean.TRUE.equals(action.apply(context.config().profile,new Object[]{context.level(),context.chunkGenerator(),context.random(),context.origin()}));}};
        MapCodec<Filter> filter=Codec.STRING.fieldOf("biome_tag").xmap(Filter::new,value->value.tagName);filterType=()->filter;
        NativeRegistries.append(BuiltInRegistries.FEATURE,namespace+":"+name,feature);NativeRegistries.append(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE,namespace+":"+name+"_biome_filter",filterType);
    }
    public Object feature(String profile){return new ConfiguredFeature<>(feature,new Profile(profile));}
    public Object biomeFilter(String tag){return new Filter(tag);}
    @Override
    @SuppressWarnings("unchecked")
    public Object placedFeature(String profile, Object configuredHolder, int rarity, int depth, String heightmap, String biomeTag) {
        // Older CE builds may return a raw Feature instead of a ConfiguredFeature.
        Holder<ConfiguredFeature<?, ?>> holder = configuredHolder instanceof Holder<?> h && h.value() instanceof ConfiguredFeature<?, ?>
                ? (Holder<ConfiguredFeature<?, ?>>) h : Holder.direct((ConfiguredFeature<?, ?>) feature(profile));
        return new PlacedFeature(holder, java.util.List.of(
                RarityFilter.onAverageOnceEvery(rarity), InSquarePlacement.spread(),
                SurfaceWaterDepthFilter.forMaxDepth(depth),
                HeightmapPlacement.onHeightmap(net.minecraft.world.level.levelgen.Heightmap.Types.valueOf(heightmap)),
                new Filter(biomeTag)));
    }
    public void close(){callback=null;}
    private final class Filter extends PlacementFilter {
        final String tagName;final TagKey<net.minecraft.world.level.biome.Biome> tag;
        Filter(String name){tagName=name;tag=TagKey.create(Registries.BIOME,net.minecraft.resources.ResourceLocation.parse(name));}
        protected boolean shouldPlace(PlacementContext context,RandomSource random,BlockPos position){return context.getLevel().getBiome(position).is(tag);}
        public PlacementModifierType<?> type(){return filterType;}
    }
}
