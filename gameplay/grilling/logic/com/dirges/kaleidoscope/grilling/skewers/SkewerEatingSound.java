package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.grilling.grill.GrillAudio;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.*;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;

/** One invisible client source for the eater, so stopping it never stops another actor's clip. */
public final class SkewerEatingSound implements AutoCloseable {
    private final Player actor;
    private final net.momirealms.craftengine.core.entity.player.Player client;
    private final UUID world;
    private final int id=EntityUtils.ENTITY_COUNTER.incrementAndGet();
    private final Object remove,sound;
    private final GrillAudio.Binding packets;
    private final NativeSkewerSound hooks;
    private final KaleidoscopeGrillingPlugin plugin;
    private final BiFunction<Object,Object,Object> handler;
    private final long length;
    private long next;
    private double x,y,z;
    private boolean closed;
    public SkewerEatingSound(KaleidoscopeGrillingPlugin plugin,Player actor,SkewerConsumption profile,GrillAudio.Binding packets,NativeSkewerSound hooks){
        this.plugin=plugin;this.actor=actor;this.packets=packets;this.hooks=hooks;client=BukkitAdaptor.adapt(actor);world=actor.getWorld().getUID();
        sound=SoundUtils.getOrCreateSoundHolder(Key.of("kaleidoscope_grilling:"+profile.sound()));length=profile.soundNanos();next=System.nanoTime()+length;
        var ids=new IntArrayList();ids.add(id);remove=ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids);
        var point=actor.getLocation();x=point.getX();y=point.getY();z=point.getZ();
        handler=hooks.start(actor);
        try{
            Object spawn=ClientboundAddEntityPacketProxy.INSTANCE.newInstance(id,UUID.randomUUID(),x,y,z,0,0,EntityTypesProxy.ITEM_DISPLAY,0,Vec3Proxy.ZERO,0);
            CraftEnginePackets.sendAll(client, List.of(spawn,play()));
        }catch(RuntimeException error){close();throw error;}
    }
    public synchronized void tick(){
        if(closed)return;if(!world.equals(actor.getWorld().getUID())){close();return;}
        var position=actor.getLocation();if(x!=position.getX()||y!=position.getY()||z!=position.getZ()){
            x=position.getX();y=position.getY();z=position.getZ();
            CraftEnginePackets.send(client, com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().packetOperation("entity_position",id,x,y,z));
        }
        long now=System.nanoTime();if(now-next>=0){CraftEnginePackets.send(client, play());next=now+length;}
    }
    private Object play(){return packets.create(sound,SoundSourceProxy.PLAYERS,client.minecraftPlayer(),id,ThreadLocalRandom.current().nextLong(),1,1);}
    @Override public synchronized void close(){if(closed)return;closed=true;hooks.stop(actor.getUniqueId(),handler);try{CraftEnginePackets.send(client, remove);}catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Could not remove skewer eating sound source",error);}}
}
