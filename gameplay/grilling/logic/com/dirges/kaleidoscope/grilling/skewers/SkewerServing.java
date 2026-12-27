package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.rack.RackStackTransfers;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class SkewerServing {
    private SkewerServing(){ }
    private static List<ItemStack> inventory(Player player){var values=new ArrayList<ItemStack>(37);for(var item:player.getInventory().getStorageContents())values.add(item==null?ItemStack.empty():item.clone());values.add(player.getInventory().getItemInOffHand().clone());return values;}
    private static void set(Player player,int slot,ItemStack item){if(slot==36)player.getInventory().setItemInOffHand(item);else player.getInventory().setItem(slot,item);}
    public static boolean start(Player player,EquipmentSlot hand,ItemStack serving,KaleidoscopeGrillingPlugin plugin){
        if(!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player))return false;
        int selected=player.getInventory().getHeldItemSlot();var before=inventory(player);var origin=player.getLocation();var plan=SkewerServingPlan.fromSnapshot(before,selected,hand==EquipmentSlot.OFF_HAND,serving);
        org.bukkit.entity.Item[] offered={null};boolean committed=false;
        try {
            if(!plan.dropped().isEmpty()){
                var point=player.getEyeLocation().subtract(0,.3,0);var random=ThreadLocalRandom.current();double angle=random.nextDouble()*Math.PI*2,spread=random.nextDouble()*.02;
                var velocity=point.getDirection().multiply(.3).add(new org.bukkit.util.Vector(Math.cos(angle)*spread,.1+(random.nextDouble()-random.nextDouble())*.1,Math.sin(angle)*spread));
                var dropped=player.getWorld().dropItem(point,plan.dropped(),entity->{offered[0]=entity;entity.setPickupDelay(40);entity.setThrower(player.getUniqueId());entity.setVelocity(velocity);});
                if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(dropped)||!dropped.isValid()||!dropped.getItemStack().equals(plan.dropped()))return false;
                var event=new PlayerDropItemEvent(player,dropped);Bukkit.getPluginManager().callEvent(event);if(event.isCancelled())return false;
                if(!Bukkit.isOwnedByCurrentRegion(dropped)||!dropped.isValid()||!dropped.getItemStack().equals(plan.dropped()))return false;
            }
            if(!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player)||!origin.equals(player.getLocation())||selected!=player.getInventory().getHeldItemSlot()||!RackStackTransfers.unchanged(before, player.getInventory().getStorageContents(), player.getInventory().getItemInOffHand()))return false;
            // No callbacks occur between these native inventory writes; publish the prepared batch once.
            int held=hand==EquipmentSlot.OFF_HAND?36:selected;
            try{set(player,held,plan.items().get(held));for(int slot=0;slot<37;slot++)if(slot!=held&&!before.get(slot).equals(plan.items().get(slot)))set(player,slot,plan.items().get(slot));}
            catch(RuntimeException failure){if(Bukkit.isOwnedByCurrentRegion(player))for(int slot=0;slot<37;slot++)set(player,slot,before.get(slot));throw failure;}
            committed=true;return true;
        }finally{if(!committed&&offered[0]!=null)com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup.discard(offered[0],plugin.getLogger());}
    }
}
