package com.dirges.kaleidoscope.grilling.generation;

import com.dirges.kaleidoscope.grilling.orchard.PepperNative;
import com.dirges.kaleidoscope.grilling.orchard.PepperTreePlan;
import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.runtime.world.compat.NativeWorldgen;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import org.bukkit.event.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Native vegetation-stage placement; block I/O stays inside the supplied WorldGenLevel. */
public final class PepperWorldgen extends RetainingSectionParser implements Listener,AutoCloseable {
    private record Profile(Key id,int rarity,int maxWaterDepth,String heightmap,Key biomeTag,Key log,Key leaves) { }
    private record Palette(Object log,Object[][] leaves) { }
    private record Resolved(Profile profile,Palette palette,Object placed,Object registered,Supplier<String> label) { }
    private final KaleidoscopeGrillingPlugin plugin;
    private final Consumer<Object[]> beforeDecoration;
    private final LoadingStage stage=new LoadingStage("grilling pepper worldgen");
    private final Map<Key,Profile> pending=new LinkedHashMap<>();
    private volatile Map<Key,Profile> profiles=Map.of();
    private volatile Map<Key,Resolved> snapshot=Map.of();
    private volatile Map<String,Resolved> nativeSnapshot=Map.of();
    private final java.util.function.BiFunction<String,Object[],Boolean> nativeHandler=this::nativePlace;
    private volatile boolean ready,closed;
    private boolean failed;
    private NativePepperDecoration hook;
    private static final Object DIRT=net.momirealms.craftengine.bukkit.util.BlockTags.getOrCreate(Key.of(PepperTreePlan.SOIL_TAG));
    public PepperWorldgen(KaleidoscopeGrillingPlugin plugin,Consumer<Object[]> beforeDecoration){this.plugin=plugin;this.beforeDecoration=Objects.requireNonNull(beforeDecoration);}
    public void install(){NativePepperTypes.bind(nativeHandler);try{hook=new NativePepperDecoration(getClass().getClassLoader(),NativeWorldgen.vegetationStep(),this::decorate);}catch(RuntimeException|Error failure){NativePepperTypes.unbind(nativeHandler);throw failure;}}
    private boolean contentReady(){return ready&&!closed&&!snapshot.isEmpty()&&plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    public boolean generationReady(){return contentReady()&&hook!=null&&net.momirealms.craftengine.core.plugin.config.Config.generationFeature();}
    public int profileCount(){return profiles.size();}
    @Override public Key type(){return Key.of("kaleidoscope_grilling:pepper_worldgen");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.BLOCK);}
    @Override public int count(){return pending.size();}
    @Override public void preProcess(){ready=false;pending.clear();clearIdToPath();failed=false;}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {

        int rarity=data.getInt("rarity",16),depth=data.getInt("max_water_depth",0);
        if(rarity<1||depth<0||!data.getString("step","vegetal_decoration").equals("vegetal_decoration"))throw new IllegalArgumentException("Invalid pepper placement limits or decoration step");
        pending.put(id,new Profile(id,rarity,depth,data.getString("heightmap","OCEAN_FLOOR"),data.getNonNullIdentifier("biome_tag"),data.getNonNullIdentifier("log"),data.getNonNullIdentifier("leaves")));
    }
    @Override public void postProcess(){if(!failed)profiles=Collections.unmodifiableMap(new LinkedHashMap<>(pending));else plugin.getLogger().warning("Pepper worldgen configuration failed; retaining previous profiles.");}
    @EventHandler(priority=EventPriority.MONITOR) public void reload(CraftEngineReloadEvent event){bind();}
    @EventHandler(priority=EventPriority.MONITOR) public void reload(ServerResourcesReloadedEvent event){if(!CraftEngine.instance().isReloading())bind();}
    private void bind() {
        ready=false;
        if(closed||!plugin.isEnabled())return;
        var next=new LinkedHashMap<Key,Resolved>();var named=new LinkedHashMap<String,Resolved>();
        for(Profile profile:profiles.values()) {
            var log=Objects.requireNonNull(CraftEngineBlocks.byId(profile.log),"Missing pepper log: "+profile.log);
            var leaves=Objects.requireNonNull(CraftEngineBlocks.byId(profile.leaves),"Missing pepper leaves: "+profile.leaves).defaultState();
            var states=new Object[2][8];
            for(int fruit=0;fruit<2;fruit++)for(int distance=1;distance<=7;distance++)states[fruit][distance]=leaves.with(leaves.<Integer>getProperty("distance"),distance)
                .with(leaves.<Boolean>getProperty("persistent"),false).with(leaves.<Boolean>getProperty("waterlogged"),false).with(leaves.<Boolean>getProperty("has_pepper"),fruit==1).customBlockState().minecraftState();
            var palette=new Palette(log.defaultState().customBlockState().minecraftState(),states);
            Object placed=PepperGenerationAccess.placed(profile.id,profile.rarity,profile.maxWaterDepth,profile.heightmap,profile.biomeTag);
            var resolved=new Resolved(profile,palette,placed,PepperGenerationAccess.registeredPlaced(profile.id),profile.id::asString);next.put(profile.id,resolved);named.put(profile.id.asString(),resolved);
        }
        snapshot=Collections.unmodifiableMap(next);nativeSnapshot=Collections.unmodifiableMap(named);ready=true;
    }
    private void decorate(Object[] args) {
        if(!closed&&plugin.isEnabled())beforeDecoration.accept(args);
        if(args.length<8||!Boolean.TRUE.equals(args[7])||!generationReady())return;
        @SuppressWarnings("unchecked") var steps=(List<Object>)args[2];int step=(int)args[6];if(step>=steps.size())return;
        var current=snapshot;var features=NativeWorldgen.features(steps.get(step));int index=features.size();
        try {
            for(var resolved:current.values()) {
                if(!generationReady()||current!=snapshot)return;
                if(resolved.registered != null && features.contains(resolved.registered))continue;
                NativeWorldgen.seed(
                        args[0], resolved.placed, args[3], args[1], (long)args[5], index++, step);
                NativeWorldgen.generating(args[0],resolved.label);
                NativeGameplay.bridge().placeFeature(
                        args[0], args[4], resolved.placed, args[3], args[1]);
            }
        } finally {NativeWorldgen.generating(args[0],null);}
    }
    private boolean nativePlace(String profile,Object[] args){var resolved=nativeSnapshot.get(profile);return resolved!=null&&place(resolved.profile,resolved.palette,args[0],args[2],args[3]);}
    private boolean current(Profile profile,Palette palette){var resolved=snapshot.get(profile.id);return contentReady()&&resolved!=null&&resolved.palette==palette;}
    private boolean place(Profile profile,Palette palette,Object level,Object random,Object nativeOrigin) {
        if(!current(profile,palette))return false;
        var origin=LocationUtils.fromBlockPos(nativeOrigin);
        if(!PepperGenerationAccess.area(level,origin.x(),origin.z()))return false;
        var positions=new HashMap<PepperTreePlan.Pos,Object>();var reads=new LinkedHashMap<PepperTreePlan.Pos,Object>();
        java.util.function.Function<PepperTreePlan.Pos,Object> nativePos=pos->positions.computeIfAbsent(pos,value->BlockPosProxy.INSTANCE.newInstance(origin.x()+value.x(),origin.y()+value.y(),origin.z()+value.z()));
        java.util.function.Predicate<PepperTreePlan.Pos> readable=pos->NativeWorldgen.readable(level,nativePos.apply(pos),origin.x()+pos.x(),origin.z()+pos.z());
        java.util.function.Function<PepperTreePlan.Pos,Object> read=pos->reads.computeIfAbsent(pos,value->BlockGetterProxy.INSTANCE.getBlockState(level,nativePos.apply(value)));
        var below=new PepperTreePlan.Pos(0,-1,0);if(!readable.test(below))return false;
        var plan=PepperTreePlan.create(bound->PepperNative.nextInt(random,bound),()->PepperNative.nextFloat(random),y->{
            var pos=new PepperTreePlan.Pos(0,y,0);if(!readable.test(pos))return false;Object state=read.apply(pos);
            return !NativeWorldgen.blockEntity(state)&&(BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(state)||BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isReplaceable(state));
        },pos->readable.test(pos)&&BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(read.apply(pos)),BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(read.apply(below),DIRT));
        if(plan.isEmpty())return false;
        var chunks=new HashMap<Long,Object[]>();
        for(var cell:plan)if(!NativeWorldgen.writable(level,nativePos.apply(cell.pos()))
                ||!PepperGenerationAccess.tracked(level,origin.x()+cell.pos().x(),origin.y()+cell.pos().y(),origin.z()+cell.pos().z(),chunks))return false;
        if(!current(profile,palette))return false;
        record Written(Object pos,Object before,Object after) { }
        var written=new ArrayList<Written>();
        try {
            for(var cell:plan) {
                if(!current(profile,palette))throw new CancellationException("Pepper definitions changed during generation");
                if(!PepperGenerationAccess.tracked(level,origin.x()+cell.pos().x(),origin.y()+cell.pos().y(),origin.z()+cell.pos().z(),chunks))throw new CancellationException("CE storage detached during pepper generation");
                Object pos=nativePos.apply(cell.pos()),before=read.apply(cell.pos()),after=cell.log()?palette.log:palette.leaves[cell.pepper()?1:0][cell.distance()];
                if(BlockGetterProxy.INSTANCE.getBlockState(level,pos)!=before)throw new CancellationException("Pepper target changed during generation");
                written.add(new Written(pos,before,after));
                if(!LevelWriterProxy.INSTANCE.setBlock(level,pos,after,3)&&BlockGetterProxy.INSTANCE.getBlockState(level,pos)!=after)throw new IllegalStateException("Native pepper write rejected");
            }
            return true;
        } catch(RuntimeException error) {
            for(int index=written.size()-1;index>=0;index--) {
                var value=written.get(index);
                if(BlockGetterProxy.INSTANCE.getBlockState(level,value.pos)==value.after)try {
                    if(!LevelWriterProxy.INSTANCE.setBlock(level,value.pos,value.before,3))error.addSuppressed(new IllegalStateException("Native pepper rollback rejected"));
                } catch(RuntimeException rollback){error.addSuppressed(rollback);}
            }
            if(error instanceof CancellationException&&error.getSuppressed().length==0)return false;
            throw error;
        }
    }
    @Override public void close(){closed=true;ready=false;snapshot=Map.of();nativeSnapshot=Map.of();NativePepperTypes.unbind(nativeHandler);if(hook!=null){hook.close();hook=null;}}
}
