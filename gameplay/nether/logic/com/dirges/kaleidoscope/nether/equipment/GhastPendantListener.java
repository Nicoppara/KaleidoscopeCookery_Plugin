package com.dirges.kaleidoscope.nether.equipment;

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Owner-region equipment events publish only UUIDs; target events never read a foreign inventory. */
public final class GhastPendantListener implements Listener,AutoCloseable {
    public static final String ID="kaleidoscope_nether:ghast_pendant";
    private final ModulePlugin plugin;
    private volatile Set<UUID> wearers=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    public GhastPendantListener(ModulePlugin plugin) { this.plugin=plugin; }
    public void start() { for(Player player:Bukkit.getOnlinePlayers())schedule(player); }
    private void schedule(Player player) { SafeScheduler.runEntity(plugin, player, () -> refresh(player)); }
    private void refresh(Player player) {
        if(closed||!Bukkit.isOwnedByCurrentRegion(player)||!player.isValid()||player.isDead())return;
        update(player.getUniqueId(),Items.id(player.getInventory().getChestplate()).equals(ID));
    }
    private void update(UUID id,boolean wearing) { var current=wearers;if(closed)return;if(wearing)current.add(id);else current.remove(id); }
    @EventHandler(priority=EventPriority.MONITOR) public void armor(PlayerArmorChangeEvent event) {
        if(!closed&&Bukkit.isOwnedByCurrentRegion(event.getPlayer())&&event.getSlotType()==PlayerArmorChangeEvent.SlotType.CHEST)
            update(event.getPlayer().getUniqueId(),Items.id(event.getNewItem()).equals(ID));
    }
    @EventHandler(priority=EventPriority.MONITOR) public void join(PlayerJoinEvent event) { schedule(event.getPlayer()); }
    @EventHandler(priority=EventPriority.MONITOR) public void respawn(PlayerRespawnEvent event) { schedule(event.getPlayer()); }
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent event) { update(event.getPlayer().getUniqueId(),false); }
    @EventHandler(priority=EventPriority.MONITOR) public void death(PlayerDeathEvent event) { update(event.getEntity().getUniqueId(),false); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void target(EntityTargetLivingEntityEvent event) {
        if(closed||!(event.getEntity() instanceof Ghast)||!(event.getTarget() instanceof Player player))return;
        if(Bukkit.isOwnedByCurrentRegion(player))refresh(player);
        if(wearers.contains(player.getUniqueId()))event.setTarget(null);
    }
    @Override public void close() { closed=true;HandlerList.unregisterAll(this);var previous=wearers;wearers=Set.of();previous.clear(); }
}
