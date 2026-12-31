package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** A per-position player head profile. No PlayerInfo packets or shared skin resources are changed. */
public final class DedicatedTapHead implements BlockEntityElement {
    private static final Set<DedicatedTapHead> LIVE=ConcurrentHashMap.newKeySet();
    private final KaleidoscopeTavernPlugin plugin;
    private final TapController owner;
    private final BlockPos pos;
    private final Map<UUID,Player> viewers=new ConcurrentHashMap<>();
    private volatile List<Object> packets;
    private volatile Object restore;
    private volatile boolean active;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask pending;
    public static boolean supported(){return Boolean.TRUE.equals(NativeGameplay.bridge().packetOperation("dedicated_head_supported"));}
    public DedicatedTapHead(KaleidoscopeTavernPlugin plugin,TapController owner){this.plugin=plugin;this.owner=owner;this.pos=owner.blockEntity().pos;prepare(owner.blockEntity().blockState);}
    private void prepare(ImmutableBlockState state){
        String facing=state.get(state.<Direction>getProperty("facing")).name();
        packets=List.of((Object[])NativeGameplay.bridge().packetOperation("dedicated_head",pos.x(),pos.y(),pos.z(),facing));
        Object vanilla=state.visualBlockState().minecraftState();
        restore=NativeGameplay.bridge().packetOperation("update",net.momirealms.craftengine.bukkit.util.LocationUtils.toBlockPos(pos),vanilla);
    }
    @Override public boolean initialForceVisible(Player player){return true;}
    @Override public void show(Player player){if(active&&plugin.isEnabled()){viewers.put(player.uuid(),player);CraftEnginePackets.sendAll(player, packets);}}
    @Override public void update(Player player){if(active&&viewers.get(player.uuid())==player)CraftEnginePackets.sendAll(player, packets);}
    @Override public void hide(Player player){viewers.remove(player.uuid(),player);}
    @Override public void activate(){active=true;LIVE.add(this);}
    @Override public void deactivate(){
        active=false;LIVE.remove(this);if(pending!=null){pending.cancel();pending=null;}viewers.clear();
    }
    public void changed(ImmutableBlockState next){
        prepare(next);
        if(!active||pending!=null||owner.blockEntity().world==null)return;
        var world=(org.bukkit.World)owner.blockEntity().world.world.platformWorld();
        pending=ModuleTasks.region().runDelayed(plugin,world,pos.x()>>4,pos.z()>>4,task->{
            pending=null;if(active&&owner.validRoot())viewers.values().forEach(this::update);
        },1);
    }
    public static void forget(org.bukkit.entity.Player player){for(var value:LIVE)value.viewers.computeIfPresent(player.getUniqueId(),(id,session)->session.platformPlayer()==player?null:session);}
    public static void closeAll(){for(var value:List.copyOf(LIVE)){value.viewers.values().forEach(player->CraftEnginePackets.send(player, value.restore));value.deactivate();}}
    public static void install(KaleidoscopeTavernPlugin plugin){
        TapCarrierArguments.install();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,new org.bukkit.event.Listener(){
            @org.bukkit.event.EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event){forget(event.getPlayer());}
        });
    }
}
