package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import com.dirges.kaleidoscope.runtime.scheduler.ClientTickDispatcher;
import com.dirges.kaleidoscope.tavern.drinking.MovementNative;
import com.dirges.kaleidoscope.tavern.drinking.MovementRules;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class WorldLiquorMotion implements Listener,AutoCloseable {
    static final String MULTI="kaleidoscope_world_liquor:multi_jump",BOAT="kaleidoscope_world_liquor:boating_master",FROST="kaleidoscope_world_liquor:frost_walker";
    private static final String BOAT_CHANNEL="boating_master/self_v1";
    private static final class State {
        final MovementRules.Jumps jumps=new MovementRules.Jumps();
        MovementRules.Motion last=new MovementRules.Motion(0,0,0);
        int idle;
    }
    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    private final FrostWalker frost;
    private final AutoCloseable tickSubscription;
    private final Map<UUID,State> states=new ConcurrentHashMap<>();
    private final Set<UUID> activeInputUsers=ConcurrentHashMap.newKeySet();
    private final Map<UUID,Integer> syncedBoatAmp=new ConcurrentHashMap<>();
    private volatile boolean closed;
    WorldLiquorMotion(AddonPlugin plugin,WorldLiquorEffectManager effects) {
        this.plugin=plugin;this.effects=effects; MovementNative.validate(); frost=new FrostWalker(plugin,effects);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this);
        tickSubscription = ClientTickDispatcher.register(plugin, () -> !closed && !activeInputUsers.isEmpty(), this::input);
    }
    void tick(LivingEntity entity) {
        if(closed || !(entity instanceof Player player)) return;
        int amplifier=effects.effectLevel(player,FROST); if(amplifier>=0) frost.tick(player,amplifier);
        if(effects.effectLevel(player,MULTI)>=0 || effects.effectLevel(player,BOAT)>=0) activeInputUsers.add(player.getUniqueId());
    }
    void changed(LivingEntity entity) {
        UUID id=entity.getUniqueId();
        if(effects.effectLevel(entity,FROST)<0) frost.clear(id);
        int multi=effects.effectLevel(entity,MULTI),boat=effects.effectLevel(entity,BOAT);
        State state=states.get(id); if(state!=null && multi<0) state.jumps.reset();
        if(multi<0 && boat<0) { states.remove(id); activeInputUsers.remove(id); }
        else if(entity instanceof Player) activeInputUsers.add(id);
    }
    void departed(UUID id) { resetMotion(id); syncedBoatAmp.remove(id); }
    private void resetMotion(UUID id) { states.remove(id); activeInputUsers.remove(id); frost.clear(id); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent event) { resetMotion(event.getPlayer().getUniqueId()); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fall(EntityDamageEvent event) {
        if(!closed && plugin.isEnabled() && event.getCause()==EntityDamageEvent.DamageCause.FALL && event.getEntity() instanceof LivingEntity actor
                && Bukkit.isOwnedByCurrentRegion(actor) && effects.has(actor.getUniqueId(),MULTI)) event.setCancelled(true);
    }
    private void input(Player player) {
        if(closed || activeInputUsers.isEmpty() || !activeInputUsers.contains(player.getUniqueId()) || !plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player)) return;
        int jump=effects.effectLevel(player,MULTI),boat=effects.effectLevel(player,BOAT);
        if(jump<0 && boat<0) { activeInputUsers.remove(player.getUniqueId()); return; }
        boolean localJump=jump>=0 && effects.predictsLiquorMotion(player);
        boolean localBoat=false;
        if((jump<0 || localJump) && (boat<0 || localBoat)) {states.remove(player.getUniqueId());return;}
        State state=states.computeIfAbsent(player.getUniqueId(),id->new State()); boolean moved=MovementNative.moved(player);
        if(closed) { states.remove(player.getUniqueId(),state); return; }
        if(moved) { state.last=MovementNative.known(player);state.idle=0; } else if(++state.idle>2) state.last=new MovementRules.Motion(0,0,0);
        if(!state.last.finite()) return;
        int flags = WorldLiquorEffectBridge.INSTANCE.playerInputFlags(player);
        boolean jumpPressed = (flags & 1) != 0;
        boolean forwardPressed = (flags & 2) != 0;
        if(jump>=0 && !localJump) {
            MovementRules.Motion current=state.last;
            if(EntityProxy.INSTANCE.getHurtMarked(CraftEntityProxy.INSTANCE.getEntity(player))) {
                var pending=player.getVelocity(); current=new MovementRules.Motion(pending.getX(),pending.getY(),pending.getZ());
            }
            var chest=player.getInventory().getChestplate();
            boolean allowed=!player.isFlying() && !player.isGliding() && !player.isInsideVehicle() && !player.isInWater()
                    && !player.hasPotionEffect(org.bukkit.potion.PotionEffectType.LEVITATION) && (chest==null || chest.getType()!=Material.ELYTRA);
            if(current.finite() && state.jumps.press(jump,player.isOnGround(),player.isClimbing(),jumpPressed,current.y()<0,allowed)) {
                float power=MovementNative.power(player);
                var velocity=MovementRules.jump(current,power,player.isSprinting(),player.getYaw(),false);
                if(!closed && plugin.isEnabled() && velocity.finite()) {
                    state.jumps.spend(); player.setFallDistance(0);
                    if(power>1e-5f) player.setVelocity(new Vector(velocity.x(),velocity.y(),velocity.z()));
                }
            }
        }
        if(!closed && plugin.isEnabled() && boat>=0 && !localBoat && moved && player.getVehicle() instanceof Boat vessel && Bukkit.isOwnedByCurrentRegion(vessel)
                && !vessel.getPassengers().isEmpty() && vessel.getPassengers().getFirst()==player
                && !EntityProxy.INSTANCE.getHurtMarked(CraftEntityProxy.INSTANCE.getEntity(vessel))) {
            var velocity=MovementRules.boat(state.last,boat,forwardPressed);
            // Server boat ticks erase client-controlled velocity; update the controlling client directly.
            if(velocity.finite() && !velocity.equals(state.last)) MovementNative.boat(player,vessel.getEntityId(),velocity);
        }
    }
    @Override public void close() {
        closed=true;
        org.bukkit.event.HandlerList.unregisterAll(this);
        if(!syncedBoatAmp.isEmpty()) {
            byte[] reset=new byte[0];
            for(UUID id:syncedBoatAmp.keySet()) {
                Player player=Bukkit.getPlayer(id);
            }
            syncedBoatAmp.clear();
        }
        try { tickSubscription.close(); } catch (Exception ignored) { }
        states.clear();activeInputUsers.clear();frost.close();
    }
}
