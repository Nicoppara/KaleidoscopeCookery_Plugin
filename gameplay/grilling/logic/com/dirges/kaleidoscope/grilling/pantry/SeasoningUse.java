package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.grilling.grill.GrillAudio;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.grilling.grill.SeasoningAnimation;
import com.dirges.kaleidoscope.runtime.util.Items;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.*;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Actual native start/stop owns the sound; the shared maintenance clock only follows its source. */
public final class SeasoningUse implements AutoCloseable {
    public static final String ID="kaleidoscope_grilling:pending_seasoning";
    private final KaleidoscopeGrillingPlugin plugin;
    private final Map<UUID,Use> using=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private final GrillAudio.Binding packets=GrillAudio.bind();
    private final Object sound=SoundUtils.getOrCreateSoundHolder(Key.of("kaleidoscope_grilling:shake_seasoning"));
    private volatile boolean closed;
    private final class Use {
        final Player actor;final UUID world;final int entity=EntityUtils.ENTITY_COUNTER.incrementAndGet();final Object remove;
        final Map<UUID,net.momirealms.craftengine.core.entity.player.Player> viewers=new HashMap<>();boolean ended;double x,y,z;
        Use(Player actor){this.actor=actor;world=actor.getWorld().getUID();var ids=new IntArrayList();ids.add(entity);remove=ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids);}
        synchronized void start(){
            if(ended)return;var point=actor.getLocation();x=point.getX();y=point.getY()+1;z=point.getZ();var targets=new HashSet<Player>(actor.getTrackedBy());targets.add(actor);Object nativeActor=BukkitAdaptor.adapt(actor).minecraftPlayer();
            try{for(var target:targets){if(ended)break;var client=BukkitAdaptor.adapt(target);if(client==null)continue;viewers.put(target.getUniqueId(),client);Object spawn=ClientboundAddEntityPacketProxy.INSTANCE.newInstance(entity,UUID.randomUUID(),x,y,z,0,0,EntityTypesProxy.ITEM_DISPLAY,0,Vec3Proxy.ZERO,0);
                CraftEnginePackets.sendAll(client, List.of(spawn,packets.create(sound,SoundSourceProxy.PLAYERS,nativeActor,entity,ThreadLocalRandom.current().nextLong(),.8f,1)));}}
            catch(RuntimeException failure){end();throw failure;}
        }
        synchronized void tick(){
            if(ended)return;var tracked=new HashSet<UUID>();for(var player:actor.getTrackedBy())tracked.add(player.getUniqueId());for(var entry:List.copyOf(viewers.entrySet()))if(!entry.getKey().equals(actor.getUniqueId())&&!tracked.contains(entry.getKey())){CraftEnginePackets.send(entry.getValue(), remove);viewers.remove(entry.getKey());}
            var point=actor.getLocation();double nx=point.getX(),ny=point.getY()+1,nz=point.getZ();if(x==nx&&y==ny&&z==nz)return;x=nx;y=ny;z=nz;
            Object move=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().packetOperation("entity_position",entity,x,y,z);for(var client:viewers.values())CraftEnginePackets.send(client, move);
        }
        synchronized void end(){if(ended)return;ended=true;for(var client:viewers.values())try{CraftEnginePackets.send(client, remove);}catch(RuntimeException failure){report(failure);}viewers.clear();}
    }
    public SeasoningUse(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    public void started(LivingEntity actor){
        stop(actor);if(closed||!(actor instanceof Player player)||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player)||!player.hasActiveItem()||!Items.id(player.getActiveItem()).equals(ID))return;
        try{var use=new Use(player);Use previous;synchronized(using){if(closed)return;previous=using.put(player.getUniqueId(),use);}if(previous!=null)previous.end();use.start();}
        catch(RuntimeException failure){stop(actor);report(failure);}
    }
    public void tick(Player player){
        var use=using.get(player.getUniqueId());if(use==null||use.actor!=player)return;
        try{if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player)||Bukkit.getPlayer(player.getUniqueId())!=player||!player.getWorld().getUID().equals(use.world)||!player.hasActiveItem()||!Items.id(player.getActiveItem()).equals(ID)){stop(player);return;}use.tick();}
        catch(RuntimeException failure){stop(player);report(failure);}
    }
    public void stop(LivingEntity actor){var use=using.get(actor.getUniqueId());if(use!=null&&use.actor==actor&&using.remove(actor.getUniqueId(),use))use.end();}
    public Object finishNative(LivingEntity actor,Object stack){
        ItemStack original=ItemStackUtils.asCraftMirror(stack);if(!Items.id(original).equals(ID))return null;
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(actor)||original.getAmount()!=1)throw new IllegalStateException("Pending seasoning finish requires one item in its entity region");
        ItemStack result=SeasoningData.finish(original,plugin);if(result==null)throw new IllegalStateException("Finished seasoning definition unavailable; pending item retained");
        return ItemStackUtils.wrap(result).minecraftItem();
    }
    public void finished(LivingEntity actor,ItemStack food){
        if(closed||!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(actor)||!Items.id(food).equals(ID))return;
        try{stop(actor);var point=actor.getLocation();actor.getWorld().playSound(point,"kaleidoscope_grilling:action_success",SoundCategory.PLAYERS,.8f,1);actor.getWorld().spawnParticle(Particle.HAPPY_VILLAGER,point.add(0,1,0),12,.25,.35,.25,.05);}catch(RuntimeException failure){report(failure);}
    }
    private void report(Throwable failure){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Seasoning use sound failed; item use retained",failure);}
    public void prepareModels(java.nio.file.Path root)throws java.io.IOException{Item item=Item.byId(Key.of(ID));if(item!=null&&!item.isEmpty()){var model=com.dirges.kaleidoscope.runtime.util.ClientItemModels.resolve(item);if(model.isPresent())SeasoningAnimation.apply(root,model.get());}}
    @Override public void close(){List<Use> retiring;synchronized(using){if(closed)return;closed=true;retiring=List.copyOf(using.values());using.clear();}for(var use:retiring)use.end();}
}
