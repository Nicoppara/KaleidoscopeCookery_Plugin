package com.dirges.kaleidoscope.runtime.effect;

import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;


import net.kaleidoscope.lib.api.client.ClientViewService;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEquipmentPacketProxy;
import io.netty.channel.*;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EquipmentSlotProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import com.mojang.datafixers.util.Pair;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Projects authoritative state only on transitions or when a client starts tracking an active entity. */
public final class TrackedLivingEffect implements Listener, AutoCloseable {
    private final ModulePlugin plugin;
    private final Map<UUID,LivingEntity> carriers=new HashMap<>();
    public record Visibility(boolean armor, boolean hands) {
        public static final Visibility ALL = new Visibility(true, true);
        public boolean visible(boolean hand) { return hand ? hands : armor; }
    }
    private record Projection(byte bits, Visibility visibility) {}
    private final Map<UUID,Projection> flags=new HashMap<>();
    private Visibility visibility = new Visibility(false, false);

    public synchronized void visibility(Visibility next) {
        visibility = java.util.Objects.requireNonNull(next);
    }
    private final Map<Player,Mask> observers=new HashMap<>();
    private boolean closed;
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.HAND,EquipmentSlot.OFF_HAND,
            EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};

    // One handler per observer, regardless of how many hidden players they see.
    private static final class Mask extends ChannelOutboundHandlerAdapter {
        final Map<Integer, Visibility> ids = new java.util.concurrent.ConcurrentHashMap<>();
        ClientViewService.Connection connection;
        @Override public void write(ChannelHandlerContext ctx,Object msg,ChannelPromise promise)throws Exception{
            if (ClientboundSetEquipmentPacketProxy.CLASS.isInstance(msg)) {
                var proxy = ClientboundSetEquipmentPacketProxy.INSTANCE;
                int entity = proxy.getEntityId(msg);
                Visibility policy = ids.get(entity);
                if (policy != null && !policy.equals(Visibility.ALL)) {
                    var slots = proxy.getSlots(msg);
                    java.util.List<Pair<Object,Object>> copy = null;
                    for (int i = 0; i < slots.size(); i++) {
                        var slot = slots.get(i);
                        Object key = slot.getFirst();
                        boolean hand = key == EquipmentSlotProxy.MAINHAND || key == EquipmentSlotProxy.OFFHAND;
                        if (policy.visible(hand) || ItemStackProxy.INSTANCE.isEmpty(slot.getSecond())) continue;
                        if (copy == null) copy = new java.util.ArrayList<>(slots);
                        copy.set(i, new Pair<>(key, ItemStackProxy.EMPTY));
                    }
                    if (copy != null) msg = proxy.newInstance(entity, copy);
                }
            }
            super.write(ctx,msg,promise);
        }
    }
    public TrackedLivingEffect(ModulePlugin plugin){this.plugin=plugin;}
    public void start(){ModulePlugin.listen(plugin,this);}

    private static void equipment(Player viewer,LivingEntity actor,Visibility policy){
        var equipment=actor.getEquipment();
        if(equipment==null)return;
        var items=new java.util.EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
        for (var slot : SLOTS) {
            boolean hand = slot == EquipmentSlot.HAND || slot == EquipmentSlot.OFF_HAND;
            items.put(slot, policy.visible(hand) ? equipment.getItem(slot) : new ItemStack(org.bukkit.Material.AIR));
        }
        viewer.sendEquipmentChange(actor,items);
    }
    private void hide(Player viewer,LivingEntity actor,byte bits){
        if(viewer==actor || !viewer.isOnline())return;
        Mask mask=observers.computeIfAbsent(viewer,key->new Mask());
        if(mask.connection!=null && !mask.connection.active()){
            var old=mask;
            mask=new Mask();
            mask.ids.putAll(old.ids);
            release(viewer,old);
            observers.put(viewer,mask);
        }
        Visibility previous = mask.ids.put(actor.getEntityId(), visibility);
        if (!visibility.equals(previous) || mask.connection == null) {
            equipment(viewer,actor,visibility);
            if(mask.connection==null){
                Mask expected=mask;
                Runnable install=()->install(viewer,expected);
                if(Bukkit.isOwnedByCurrentRegion(viewer))install.run();
                else net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(viewer).run(plugin,task->install.run(),null);
            }
        }
        vanilla(viewer,actor,bits,true);
    }
    private synchronized void install(Player viewer,Mask mask){
        if(closed || observers.get(viewer)!=mask || mask.connection!=null)return;
        if(!viewer.isOnline()){release(viewer,mask);return;}
        try {
            mask.connection=plugin.context().clientViews().open(viewer,"grass-stealth",v->{});
        } catch(IllegalStateException disconnected){
            return;
        }
        var connection=mask.connection;
        connection.intercept("packet_handler",ClientViewService.Position.BEFORE,mask)
                .exceptionally(error->{if(connection.active())plugin.getLogger().warning("Grass equipment filter: "+error);return null;});
    }
    private void release(Player viewer,Mask mask){
        observers.remove(viewer);
        mask.ids.clear();
        if(mask.connection!=null)mask.connection.close();
    }
    private void restore(LivingEntity actor,byte bits){
        if (actor instanceof Player self) vanilla(self, actor, bits, false);
        for(var viewer:java.util.List.copyOf(observers.keySet())){
            Mask mask=observers.get(viewer);
            if(mask.ids.remove(actor.getEntityId()) == null)continue;
            if(mask.ids.isEmpty())release(viewer,mask);
            if(viewer.isOnline() && viewer.getWorld()==actor.getWorld()){
                vanilla(viewer,actor,bits,false);
                equipment(viewer,actor,Visibility.ALL);
            }
        }
    }
    private static byte flags(LivingEntity actor) {
        Object raw=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(actor).minecraftEntity();
        int bits=0;
        for(int i=0;i<8;i++) if(net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy.INSTANCE.getSharedFlag(raw,i))bits|=1<<i;
        return (byte)bits;
    }
    static byte projectedFlags(byte current, boolean active) {
        return active ? (byte) (current | 0x20) : current;
    }
    private static void vanilla(Player viewer,LivingEntity actor,byte current,boolean active){
        if (!viewer.isOnline()) return;
        var values=new java.util.ArrayList<Object>();
        net.momirealms.craftengine.bukkit.entity.data.BaseEntityData.SharedFlags.addEntityData(
                projectedFlags(current, active),values);
        var packet=net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(actor.getEntityId(),values);
        net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(viewer).sendPacket(packet,false);
    }


    public synchronized void update(LivingEntity actor,boolean active){
        if(closed || !Bukkit.isOwnedByCurrentRegion(actor))return;
        if(!active){departed(actor);return;}
        if(!actor.isValid() || actor.isDead()){departed(actor);return;}
        var id=actor.getUniqueId();
        boolean first=carriers.put(id,actor)!=actor;
        byte bits=flags(actor);
        // Vanilla can overwrite the shared flags later in the same tick.
        var previous = flags.get(id);
        if (!first && actor.getTicksLived() % 30 != 0 && previous != null
                && previous.bits == bits && previous.visibility.equals(visibility)) return;
        flags.put(id, new Projection(bits, visibility));
        // The owner is not a tracking viewer. Only project flags, never fake their inventory.
        if (actor instanceof Player self) vanilla(self, actor, bits, true);
        for(var viewer:actor.getTrackedBy())hide(viewer,actor,bits);
    }
    public synchronized void departed(LivingEntity actor){
        if(carriers.remove(actor.getUniqueId(),actor)){
            flags.remove(actor.getUniqueId());
            restore(actor,flags(actor));
        }
    }
    @EventHandler public synchronized void quit(org.bukkit.event.player.PlayerQuitEvent event){
        var viewer=event.getPlayer();
        var mask=observers.get(viewer);
        if(mask!=null)release(viewer,mask);
        departed(viewer);
    }
    @EventHandler public synchronized void untrack(io.papermc.paper.event.player.PlayerUntrackEntityEvent event){
        var viewer=event.getPlayer();
        var mask=observers.get(viewer);
        if(mask!=null && mask.ids.remove(event.getEntity().getEntityId()) != null && mask.ids.isEmpty())release(viewer,mask);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void tracking(PlayerTrackEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity actor) || !isCarrier(actor)) return;
        // Paper's track event precedes the add-entity bundle; the client validates the native ID and UUID.
        var viewer = event.getPlayer();
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin, task -> afterPairing(actor, viewer), null);
    }

    private synchronized boolean isCarrier(LivingEntity actor) {
        return !closed && carriers.get(actor.getUniqueId()) == actor;
    }

    private synchronized void afterPairing(LivingEntity actor, Player viewer) {
        if (isCarrier(actor) && actor.getTrackedBy().contains(viewer)) {
            hide(viewer,actor,flags(actor));
        }
    }
    @Override public synchronized void close(){
        closed=true;
        HandlerList.unregisterAll(this);
        for(var actor:carriers.values()){
            if(Bukkit.isOwnedByCurrentRegion(actor))restore(actor,flags(actor));
            else {
                var targets=new java.util.HashSet<Player>();
                for(var entry:observers.entrySet())if(entry.getValue().ids.remove(actor.getEntityId()) != null)targets.add(entry.getKey());
                var owner=plugin.context().owner();
                if(owner.isEnabled() && (actor instanceof Player || !targets.isEmpty()))net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(owner,task->{
                    if(!actor.isValid())return;
                    byte bits=flags(actor);
                    if (actor instanceof Player self) vanilla(self, actor, bits, false);
                    for(var viewer:actor.getTrackedBy())if(targets.contains(viewer)){
                        vanilla(viewer,actor,bits,false);
                        equipment(viewer,actor,Visibility.ALL);
                    }
                },null);
            }
        }
        for(var viewer:java.util.List.copyOf(observers.keySet()))release(viewer,observers.get(viewer));
        carriers.clear();
        flags.clear();
    }
}
