package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.plugin.StagedSectionParser;
import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import com.dirges.kaleidoscope.runtime.effect.TrackedLivingEffect;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.util.BoundingBox;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Authoritative plant/AI behavior and projection to clients with the optional renderer. */
public final class GrassStealth extends StagedSectionParser implements AutoCloseable {
    public static final String EFFECT="kaleidoscope_tavern:grass_stealth";
    static final List<String> CROPS=List.of("#kaleidoscope:crop_blocks","kaleidoscope_grilling:canola_crop","kaleidoscope_grilling:houttuynia_crop","kaleidoscope_grilling:onion_crop","kaleidoscope_grilling:sweet_potato_crop","kaleidoscopecookery:rice_crop");
    private static final class Native {
        static final Class<?> CROP,MOB;
        static final Method EXHAUST,TARGET;
        static{try{CROP=Class.forName("net.minecraft.world.level.block.CropBlock");MOB=Class.forName("net.minecraft.world.entity.Mob");EXHAUST=Class.forName("net.minecraft.world.entity.player.Player").getMethod("causeFoodExhaustion",float.class);TARGET=MOB.getMethod("setTarget",Class.forName("net.minecraft.world.entity.LivingEntity"),EntityTargetEvent.TargetReason.class);if(TARGET.getReturnType()!=boolean.class)throw new IllegalStateException("Native target-change signature changed");}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    record Selectors(Set<Key> ids,Set<Key> tags){ }
    private record Rules(Selectors plants,Selectors crops){ }
    private static final class Scope {
        final LivingEntity actor;final World world;final UUID id;final Rules rules;final AtomicBoolean reported=new AtomicBoolean();volatile boolean hidden;volatile long pulse;
        Scope(LivingEntity actor,Rules rules){this.actor=actor;this.rules=rules;world=actor.getWorld();id=actor.getUniqueId();}
    }
    private final AddonPlugin plugin;
    private final TavernEffects effects;
    private final TrackedLivingEffect renderProjection;
    private final ConcurrentMap<UUID,Scope> scopes=new ConcurrentHashMap<>();
    private volatile Rules rules;
    private Rules pending;
    private boolean failed;
    private volatile boolean closed;
    GrassStealth(AddonPlugin plugin,TavernEffects effects){
        super(EFFECT, "tavern grass stealth", LoadingStages.BLOCK);
        this.plugin=plugin;this.effects=effects;renderProjection=new TrackedLivingEffect(plugin);if(Native.EXHAUST.getReturnType()!=void.class)throw new IllegalStateException("Native exhaustion signature changed");rules=legacy();CraftEngine.instance().packManager().registerConfigSectionParser(this);}
    void start(){renderProjection.start();}
    void visibility(TrackedLivingEffect.Visibility next) { renderProjection.visibility(next); }
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){if(pending!=null||!id.equals(type()))throw new IllegalArgumentException("Expected one grass stealth profile");pending=new Rules(selectors(data.keySet().contains("plants")?data.getStringList("plants"):plugin.getConfig().getStringList("grass-stealth-plants")),selectors(data.keySet().contains("crops")?data.getStringList("crops"):CROPS));}
    @Override public void postProcess(){if(failed)return;try{rules=pending==null?legacy():pending;}catch(IllegalArgumentException error){plugin.getLogger().warning("Invalid grass stealth fallback; retaining previous rules: "+error.getMessage());}}
    private Rules legacy(){return new Rules(selectors(plugin.getConfig().getStringList("grass-stealth-plants")),selectors(CROPS));}
    static Selectors selectors(List<String> values){var ids=new HashSet<Key>();var tags=new HashSet<Key>();for(String value:values){if(value==null||value.isBlank()||value.equals("#"))throw new IllegalArgumentException("Empty grass stealth selector");boolean tag=value.startsWith("#");String name=tag?value.substring(1):value;if(!tag&&name.equals("minecraft:grass"))name="minecraft:short_grass";(tag?tags:ids).add(Key.of(name));}return new Selectors(Set.copyOf(ids),Set.copyOf(tags));}
    static boolean due(int remaining){return remaining>0&&remaining%10==0;}
    static boolean eligible(boolean crop,boolean mature,boolean tagged){return crop?mature:tagged;}
    private static boolean matches(Selectors selectors,org.bukkit.block.data.BlockData data,ImmutableBlockState custom){Key id=custom==null?BlockStateUtils.getBlockOwnerIdFromData(data):custom.owner().value().id();if(selectors.ids.contains(id))return true;for(Key tag:selectors.tags)if(custom!=null&&custom.settings().tags().contains(tag)||BlockStateUtils.isTag(data,tag))return true;return false;}
    private boolean plant(Block block,Rules rules){
        var data=block.getBlockData();var custom=CraftEngineBlocks.getCustomBlockState(block);
        if(custom!=null&&custom.isEmpty())return false;
        if(custom!=null){var crop=custom.behavior().getFirst(CropBlockBehavior.class);boolean typed=crop!=null||matches(rules.crops,data,custom);if(typed){var age=crop==null?custom.getProperty("age"):crop.ageProperty;return age instanceof IntegerProperty integer&&custom.get(integer)==integer.max;}return matches(rules.plants,data,custom);}
        boolean crop=Native.CROP.isInstance(BlockStateUtils.getBlockOwner(BlockStateUtils.blockDataToBlockState(data)));return eligible(crop,data instanceof Ageable age&&age.getAge()==age.getMaximumAge(),!crop&&matches(rules.plants,data,null));
    }
    private boolean current(LivingEntity actor,Rules rules){
        if(!actor.isValid()||actor.isDead()||!actor.isSneaking()||CraftEngine.instance().isReloading())return false;var point=actor.getLocation();var world=point.getWorld();if(!world.isChunkLoaded(point.getBlockX()>>4,point.getBlockZ()>>4)||!Bukkit.isOwnedByCurrentRegion(point))return false;
        int y=point.getBlockY();return y>=world.getMinHeight()&&y<world.getMaxHeight()&&plant(world.getBlockAt(point.getBlockX(),y,point.getBlockZ()),rules)||y+1>=world.getMinHeight()&&y+1<world.getMaxHeight()&&plant(world.getBlockAt(point.getBlockX(),y+1,point.getBlockZ()),rules);
    }
    private Scope state(LivingEntity actor){var previous=scopes.get(actor.getUniqueId());var rules=this.rules;if(previous!=null&&previous.actor==actor&&previous.world==actor.getWorld()&&previous.rules==rules)return previous;var next=new Scope(actor,rules);scopes.put(next.id,next);if(closed)scopes.remove(next.id,next);return next;}
    private boolean publish(Scope scope,boolean hidden){
        if(scope.hidden&&!hidden)scope.pulse++;
        scope.hidden=hidden;
        if(scope.actor instanceof Player human)renderProjection.update(human,hidden);
        return hidden;
    }
    void changed(LivingEntity actor){if(closed||!Bukkit.isOwnedByCurrentRegion(actor))return;if(!effects.has(actor.getUniqueId(),EFFECT)){if(actor instanceof Player human)renderProjection.update(human,false);departed(actor);return;}var scope=state(actor);publish(scope,current(actor,scope.rules));}
    void departed(LivingEntity actor){
        scopes.computeIfPresent(actor.getUniqueId(),(id,scope)->scope.actor==actor?null:scope);
        if(actor instanceof Player human)renderProjection.departed(human);
    }
    void changedWorld(Player actor){
        // The companion drops the old local avatar; a newly hidden avatar must bind again.
        renderProjection.update(actor,false);
        departed(actor);
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin,task->changed(actor),null);
    }
    boolean hidden(LivingEntity actor,World requester){
        if(closed||!effects.has(actor.getUniqueId(),EFFECT))return false;
        if(Bukkit.isOwnedByCurrentRegion(actor)){if(actor.getWorld()!=requester)return false;var scope=state(actor);return publish(scope,current(actor,scope.rules));}
        var scope=scopes.get(actor.getUniqueId());return scope!=null&&scope.actor==actor&&scope.world==requester&&scope.rules==rules&&scope.hidden;
    }
    private boolean live(Scope scope,long pulse){return !closed&&plugin.isEnabled()&&scopes.get(scope.id)==scope&&scope.rules==rules&&scope.pulse==pulse&&scope.hidden&&effects.has(scope.id,EFFECT);}
    void tick(LivingEntity actor,int remaining){
        if(closed||!Bukkit.isOwnedByCurrentRegion(actor))return;var scope=state(actor);publish(scope,current(actor,scope.rules));if(!due(remaining)||!scope.hidden)return;long pulse=++scope.pulse;var point=actor.getLocation();
        try{if(actor instanceof Player)Native.EXHAUST.invoke(CraftEntityProxy.INSTANCE.getEntity(actor),.1f);if(!live(scope,pulse))return;
            var area=new BoundingBox(point.getBlockX(),point.getBlockY(),point.getBlockZ(),point.getBlockX()+1d,point.getBlockY()+1d,point.getBlockZ()+1d).expand(32);
            EffectEntities.visit(plugin,actor,area,Native.MOB,Mob.class,()->live(scope,pulse),mob->{if(mob.getTarget()==scope.actor)clearTarget(mob);}).whenComplete((ignored,error)->{if(error!=null)report(scope,error);});
        }catch(ReflectiveOperationException|RuntimeException error){report(scope,error);}
    }
    private static void clearTarget(Mob mob){
        // Bukkit's setter supplies a null reason and deliberately skips the cancellable native event.
        try{Native.TARGET.invoke(CraftEntityProxy.INSTANCE.getEntity(mob),null,EntityTargetEvent.TargetReason.FORGOT_TARGET);}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot clear a grass-stealth target",error);}
    }
    private void report(Scope scope,Throwable error){if(scope.reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Grass stealth update failed",error);}
    @Override public void close(){if(closed)return;closed=true;scopes.clear();try{renderProjection.close();}finally{CraftEngine.instance().packManager().unregisterConfigSectionParser(this);}}
}
