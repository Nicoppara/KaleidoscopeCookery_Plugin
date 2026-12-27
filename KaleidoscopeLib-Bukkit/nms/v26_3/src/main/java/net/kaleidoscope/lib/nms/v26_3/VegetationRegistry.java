package net.kaleidoscope.lib.nms.v26_3;

import static net.kaleidoscope.lib.nms.v26_3.NativeFields.*;
import com.mojang.serialization.*;
import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
import java.util.function.BiFunction;
import net.kaleidoscope.lib.api.nativebridge.NativeContentService;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.*;

/** Typed 26.3 feature codecs live in Lib; closing a module detaches only its callback. */
final class VegetationRegistry implements NativeContentService.VegetationFeature {
    private volatile BiFunction<String,Object[],Boolean> placement;
    private final MapCodec<Plant> featureCodec;
    private final MapCodec<BiomeFilter> filterCodec;
    VegetationRegistry(String namespace,String name,BiFunction<String,Object[],Boolean> placement) {
        this.placement=Objects.requireNonNull(placement);
        String id=namespace+":"+name;
        featureCodec=Codec.STRING.optionalFieldOf("profile",id).xmap(Plant::new,Plant::profile);
        filterCodec=Codec.STRING.optionalFieldOf("biome_tag","minecraft:is_forest").xmap(BiomeFilter::new,BiomeFilter::name);
        append(BuiltInRegistries.FEATURE_TYPE,Identifier.parse(id),featureCodec);
        append(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE,Identifier.parse(id+"_biome_filter"),filterCodec);
    }
    public Object feature(String profile){return new Plant(profile);}
    public Object biomeFilter(String tag){return new BiomeFilter(tag);}
    @Override
    @SuppressWarnings("unchecked")
    public Object placedFeature(String profile, Object configuredHolder, int rarity, int depth, String heightmap, String biomeTag) {
        // 26.3 folds the configuration into the Feature itself.
        Holder<Feature> holder = configuredHolder instanceof Holder<?> h && h.value() instanceof Feature
                ? (Holder<Feature>) h : Holder.direct(new Plant(profile));
        return new PlacedFeature(holder, List.of(
                RarityFilter.onAverageOnceEvery(rarity), InSquarePlacement.spread(),
                SurfaceWaterDepthFilter.forMaxDepth(depth),
                HeightmapPlacement.onHeightmap(net.minecraft.world.level.levelgen.Heightmap.Types.valueOf(heightmap)),
                new BiomeFilter(biomeTag)));
    }
    public void close(){placement=null;}
    private final class Plant implements Feature {
        private final String profile;
        Plant(String profile){this.profile=Identifier.parse(profile).toString();}
        String profile(){return profile;}
        public MapCodec<? extends Feature> codec(){return featureCodec;}
        public boolean place(WorldGenLevel level,ChunkGenerator generator,RandomSource random,BlockPos origin) {
            var action=placement;
            return action!=null&&Boolean.TRUE.equals(action.apply(profile,new Object[]{level,generator,random,origin}));
        }
    }
    private final class BiomeFilter implements PlacementFilter {
        private final String name;
        private final TagKey<net.minecraft.world.level.biome.Biome> tag;
        BiomeFilter(String name){this.name=Identifier.parse(name).toString();tag=TagKey.create(Registries.BIOME,Identifier.parse(name));}
        String name(){return name;}
        public MapCodec<? extends PlacementFilter> codec(){return filterCodec;}
        public boolean shouldPlace(PlacementContext context,RandomSource random,BlockPos position){return context.getLevel().getBiome(position).is(tag);}
    }
    @SuppressWarnings("unchecked")
    private static synchronized <T> void append(Registry<T> source,Identifier id,T value) {
        var registry=(MappedRegistry<T>)source;
        if(source.containsKey(id))throw new IllegalArgumentException("Native codec already registered: "+id);
        if(!Boolean.TRUE.equals(read(field(MappedRegistry.class,"frozen"),registry)))throw new IllegalStateException("Native codec registry must be frozen");
        var ids=new ObjectArrayList<Holder.Reference<T>>((ObjectList<Holder.Reference<T>>)read(field(MappedRegistry.class,"byId"),registry));
        var numeric=new Reference2IntOpenHashMap<T>((Reference2IntMap<T>)read(field(MappedRegistry.class,"toId"),registry));numeric.defaultReturnValue(-1);
        var keys=new HashMap<ResourceKey<T>,Holder.Reference<T>>((Map<ResourceKey<T>,Holder.Reference<T>>)read(field(MappedRegistry.class,"byKey"),registry));
        var locations=new HashMap<Identifier,Holder.Reference<T>>((Map<Identifier,Holder.Reference<T>>)read(field(MappedRegistry.class,"byLocation"),registry));
        var values=new IdentityHashMap<T,Holder.Reference<T>>((Map<T,Holder.Reference<T>>)read(field(MappedRegistry.class,"byValue"),registry));
        var infos=new IdentityHashMap<ResourceKey<T>,RegistrationInfo>((Map<ResourceKey<T>,RegistrationInfo>)read(field(MappedRegistry.class,"registrationInfos"),registry));
        var key=ResourceKey.create(source.key(),id);var holder=Holder.Reference.createStandAlone(registry,key);
        write(field(Holder.Reference.class,"value"),holder,value);write(field(Holder.Reference.class,"tags"),holder,Set.of());holder.bindComponents(DataComponentMap.EMPTY);
        ids.add(holder);numeric.put(value,ids.size()-1);keys.put(key,holder);locations.put(id,holder);values.put(value,holder);infos.put(key,RegistrationInfo.BUILT_IN);
        write(field(MappedRegistry.class,"toId"),registry,numeric);write(field(MappedRegistry.class,"byValue"),registry,values);
        write(field(MappedRegistry.class,"registrationInfos"),registry,infos);write(field(MappedRegistry.class,"byId"),registry,ids);
        write(field(MappedRegistry.class,"componentLookup"),registry,new DataComponentLookup<>(ids));
        write(field(MappedRegistry.class,"byKey"),registry,keys);write(field(MappedRegistry.class,"byLocation"),registry,locations);
        java.lang.invoke.VarHandle.fullFence();
    }
}
