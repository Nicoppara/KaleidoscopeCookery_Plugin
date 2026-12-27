package com.dirges.kaleidoscope.grilling.generation;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.block.data.Ageable;
import org.bukkit.event.*;
import org.bukkit.event.world.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.IllegalPluginAccessException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Observe generation without writing its region; commit CE blocks later on the loaded chunk's owner. */
public final class FortressWartReplacement extends RetainingSectionParser implements Listener,AutoCloseable {
    private static final NamespacedKey RECORD=new NamespacedKey("kaleidoscope_grilling","fortress_wart_pending");
    private static final NamespacedKey CURSOR=new NamespacedKey("kaleidoscope_grilling","fortress_wart_cursor");
    private static final NamespacedKey OBSERVER=new NamespacedKey("kaleidoscope_grilling","fortress_wart_observer");
    private record Rules(Key structure,Key crop,int percentage,int budget,List<Integer> ages) { }
    private record ChunkKey(UUID world,int x,int z) { }
    private static final class Observed {
        final Rules rules;final Set<FortressWartRules.Position> positions=ConcurrentHashMap.newKeySet();
        volatile FortressWartRules.Box bounds;
        Observed(Rules rules){this.rules=rules;}
    }
    private final AddonPlugin plugin;
    private final long activation;
    private final LoadingStage stage=new LoadingStage("grilling fortress wart replacement");
    private final Map<ChunkKey,Observed> observed=new ConcurrentHashMap<>();
    private final Map<ChunkKey,Job> jobs=new ConcurrentHashMap<>();
    private final Set<ChunkKey> reported=ConcurrentHashMap.newKeySet();
    private final FortressWartRules.Budget budget=new FortressWartRules.Budget();
    private volatile Rules rules;
    private Rules pending;
    private boolean failed;
    private volatile boolean closed;
    private final java.util.concurrent.atomic.AtomicBoolean boundsFailure=new java.util.concurrent.atomic.AtomicBoolean();
    public FortressWartReplacement(AddonPlugin plugin) {
        this.plugin=plugin;activation=plugin.activation();
        NativeFortressBounds.validate();
        if(!CraftEngine.instance().packManager().registerConfigSectionParser(this))throw new IllegalStateException("Fortress replacement parser already registered");
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
    }
    @Override public Key type(){return Key.of("kaleidoscope_grilling:fortress_wart_replacement");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.BLOCK);}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {
        if(closed)return;if(pending!=null)throw new IllegalArgumentException("Expected one fortress replacement profile");
        var ages=data.getList("age_mapping",value->value.getAsInt());int percentage=data.getInt("percentage",25),limit=data.getInt("blocks_per_tick",2048);
        if(percentage<0||percentage>100||limit<1)throw new IllegalArgumentException("Invalid fortress percentage/work budget");
        Key crop=data.getNonNullIdentifier("replacement");new FortressWartRules.Plan(crop.asString(),ages,List.of());states(crop,ages);
        pending=new Rules(data.getNonNullIdentifier("structure"),crop,percentage,limit,List.copyOf(ages));
    }
    @Override public void postProcess() {
        if(closed)return;
        if(failed){plugin.getLogger().warning("Fortress replacement reload failed; retaining previous rules.");return;}
        rules=pending;
        if(rules==null){for(Job job:jobs.values())job.stop();return;}
        Rules scheduled = rules;
        submit(() -> LoadedEntityScanner.scanChunks(plugin, World.Environment.NETHER, chunk -> {
            if (active() && rules == scheduled) bind(chunk.getWorld(), chunk.getX(), chunk.getZ(), true);
        }));
    }
    private boolean active(){return !closed&&plugin.isEnabled()&&plugin.activation()==activation;}
    private void submit(Runnable enqueue){if(!active())return;try{enqueue.run();}catch(IllegalPluginAccessException disabled){if(active())throw disabled;}}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void generated(AsyncStructureGenerateEvent event) {
        Rules current=rules;
        if(!active()||current==null||event.getCause()!=AsyncStructureGenerateEvent.Cause.WORLD_GENERATION||event.getWorld().getEnvironment()!=World.Environment.NETHER
                ||!event.getStructure().getKey().asString().equals(current.structure.asString()))return;
        var key=new ChunkKey(event.getWorld().getUID(),event.getChunkX(),event.getChunkZ());
        // Keep candidate capture as a fallback for generation contexts unsupported by the bounded native observer.
        event.setBlockTransformer(OBSERVER,(region,x,y,z,state,phase)->{
            if(!active()||state.getType()!=Material.NETHER_WART||x>>4!=key.x||z>>4!=key.z)return state;
            var batch=observed.computeIfAbsent(key,ignored->new Observed(current));var pos=new FortressWartRules.Position(x,y,z);
            if(FortressWartRules.selected(pos,batch.rules.percentage))batch.positions.add(pos);
            if(!active())observed.remove(key,batch);
            return state;
        });
    }
    public void decoration(Object[] context) {
        Rules current=rules;if(!active()||current==null||current.percentage==0)return;
        try {
            var origin=LocationUtils.fromBlockPos(context[1]);int x=origin.x()>>4,z=origin.z()>>4;
            var capture=NativeFortressBounds.capture(context[0],x,z,current.structure);
            if(capture==null||capture.bounds()==null||!active())return;
            var key=new ChunkKey(capture.world().getUID(),x,z);
            observed.compute(key,(ignored,previous)->{
                var batch=previous==null?new Observed(current):previous;
                batch.bounds=batch.bounds==null?capture.bounds():batch.bounds.union(capture.bounds());return batch;
            });
            if(!active())observed.remove(key);
        }catch(RuntimeException failure) {
            if(boundsFailure.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Fortress bounds observation unavailable; retaining structure-event candidate fallback",failure);
        }
    }
    @EventHandler public void loaded(ChunkLoadEvent event) {
        if (event.getWorld().getEnvironment() == World.Environment.NETHER) {
            queue(event.getWorld(), event.getChunk().getX(), event.getChunk().getZ());
        }
    }
    private void queue(World world,int x,int z){submit(()->net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,world,x,z,task->bind(world,x,z,true)));}
    private static boolean owned(World world,int x,int z){return Bukkit.isOwnedByCurrentRegion(world,x,z)&&world.isChunkLoaded(x,z);}
    private void bind(World world,int x,int z,boolean start) {
        var key=new ChunkKey(world.getUID(),x,z);
        if(!active()||!owned(world,x,z)||jobs.containsKey(key))return;
        Chunk chunk=world.getChunkAt(x,z);var data=chunk.getPersistentDataContainer();
        try {
            byte[] record=data.get(RECORD,PersistentDataType.BYTE_ARRAY);Observed batch=observed.remove(key);
            if(record==null&&batch!=null&&(batch.bounds!=null||!batch.positions.isEmpty())) {
                FortressWartRules.Plan plan;
                if(batch.bounds!=null)plan=new FortressWartRules.Plan(batch.rules.crop.asString(),batch.rules.ages,List.of(),batch.bounds,batch.rules.percentage);
                else {
                    var positions=batch.positions.stream().sorted(Comparator.comparingInt(FortressWartRules.Position::x).thenComparingInt(FortressWartRules.Position::z).thenComparingInt(FortressWartRules.Position::y)).toList();
                    plan=new FortressWartRules.Plan(batch.rules.crop.asString(),batch.rules.ages,positions);
                }
                record=FortressWartRules.encode(plan);
                data.set(RECORD,PersistentDataType.BYTE_ARRAY,record);data.set(CURSOR,PersistentDataType.INTEGER,0);
            }
            if(record==null||!start||rules==null)return;
            var plan=FortressWartRules.decode(record,x,z,world.getMinHeight(),world.getMaxHeight());Key.of(plan.crop());
            int cursor=data.getOrDefault(CURSOR,PersistentDataType.INTEGER,0);
            if(cursor<0||cursor>plan.size())throw new IOException("Invalid fortress progress cursor");
            var job=new Job(key,world,plan,cursor);
            if(jobs.putIfAbsent(key,job)!=null)return;
            if(!active()){jobs.remove(key,job);return;}
            try{job.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.region().runAtFixedRate(plugin,world,x,z,tick->job.tick(),1,1);}
            catch(IllegalPluginAccessException disabled){jobs.remove(key,job);if(active())throw disabled;}
        }catch(IOException|IllegalArgumentException invalid){if(reported.add(key))plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid fortress replacement data; retained chunk data at "+x+","+z,invalid);}
    }
    private static ImmutableBlockState[] states(Key id,List<Integer> ages) {
        var block=CraftEngineBlocks.byId(id);if(block==null)throw new IllegalArgumentException("Missing fortress crop: "+id);
        var state=block.defaultState();var age=state.<Integer>getProperty("age");var red=state.<Boolean>getProperty("red_variant");
        if(age==null||red==null)throw new IllegalArgumentException("Fortress crop requires age/red_variant");
        var result=new ImmutableBlockState[4];for(int i=0;i<4;i++)result[i]=state.with(age,ages.get(i)).with(red,true);return result;
    }
    private final class Job {
        final ChunkKey key;final World world;final FortressWartRules.Plan plan;int cursor;volatile ScheduledTask task;
        Job(ChunkKey key,World world,FortressWartRules.Plan plan,int cursor){this.key=key;this.world=world;this.plan=plan;this.cursor=cursor;}
        void tick() {
            Rules currentRules=rules;
            if(!active()||currentRules==null||jobs.get(key)!=this||!owned(world,key.x,key.z)){stop();return;}
            if(CraftEngine.instance().isReloading()||CraftEngine.instance().isEnabling())return;
            int count=budget.take(currentRules.budget,plan.size()-cursor,Bukkit::getCurrentTick);
            if(count==0&&cursor<plan.size())return;
            var data=world.getChunkAt(key.x,key.z).getPersistentDataContainer();
            int before=cursor;
            try {
                var replacements=states(Key.of(plan.crop()),plan.ages());
                for(int checked=0;checked<count&&active()&&owned(world,key.x,key.z)&&!CraftEngine.instance().isReloading();checked++) {
                    var pos=plan.position(cursor);
                    if(!plan.selected(pos)){cursor++;continue;}
                    var block=world.getBlockAt(pos.x(),pos.y(),pos.z());var current=block.getBlockData();
                    if(current.getMaterial()==Material.NETHER_WART&&current instanceof Ageable age) {
                        // Source flag 2 updates clients without cascading neighbor physics; CE owns chunk persistence.
                        if(!CraftEngineBlocks.place(block.getLocation(),replacements[age.getAge()],2,false,false)) {
                            if(reported.add(key))plugin.getLogger().warning("CE refused fortress replacement; retaining pending chunk batch at "+key.x+","+key.z);
                            stop();break;
                        }
                    }
                    cursor++;
                }
            }catch(RuntimeException failure){if(reported.add(key))plugin.getLogger().log(java.util.logging.Level.WARNING,"Fortress replacement paused; chunk batch retained",failure);stop();}
            finally {
                if(owned(world,key.x,key.z)) {
                    if(cursor==plan.size()){data.remove(RECORD);data.remove(CURSOR);stop();}
                    else if(cursor!=before)data.set(CURSOR,PersistentDataType.INTEGER,cursor);
                }
            }
        }
        void stop(){jobs.remove(key,this);if(task!=null)task.cancel();}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void unloading(ChunkUnloadEvent event) {
        if (event.getWorld().getEnvironment() != World.Environment.NETHER) return;
        Chunk chunk=event.getChunk();var key=new ChunkKey(event.getWorld().getUID(),chunk.getX(),chunk.getZ());
        bind(event.getWorld(),chunk.getX(),chunk.getZ(),false);var job=jobs.remove(key);if(job!=null)job.stop();reported.remove(key);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void worldUnloaded(WorldUnloadEvent event) {
        if (event.getWorld().getEnvironment() != World.Environment.NETHER) return;
        UUID id=event.getWorld().getUID();observed.keySet().removeIf(key->key.world.equals(id));
        for(var entry:jobs.entrySet())if(entry.getKey().world.equals(id))entry.getValue().stop();reported.removeIf(key->key.world.equals(id));
    }
    @Override public void close(){closed=true;for(Job job:jobs.values())job.stop();observed.clear();reported.clear();CraftEngine.instance().packManager().unregisterConfigSectionParser(type().asString());}
}
