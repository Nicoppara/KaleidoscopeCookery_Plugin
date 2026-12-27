package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Repair single legacy buckets without truncating oversized stacks or replacing operator settings. */
public final class OilBucketItems {
    private static final Set<String> IDS=Set.of("kaleidoscope_grilling:canola_oil_bucket","kaleidoscope_grilling:secret_chili_oil_bucket","kaleidoscope_grilling:premium_chili_oil_bucket");
    private static final Map<Object,Boolean> SINGLE=new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicBoolean REPORTED=new java.util.concurrent.atomic.AtomicBoolean();
    private OilBucketItems(){ }
    public static void reload(){SINGLE.clear();}
    public static boolean repair(ItemStack item){
        if(item==null||item.isEmpty()||item.getType()!=Material.PAPER||item.getAmount()!=1||item.getMaxStackSize()!=64)return false;
        try{
        var definition=CraftEngineItems.byItemStack(item);if(definition==null||!IDS.contains(definition.id().asString()))return false;
        Boolean allowed=SINGLE.get(definition);
        if(allowed==null){allowed=definition.buildBukkitItem().getMaxStackSize()==1;SINGLE.putIfAbsent(definition,allowed);}
        if(!allowed)return false;com.dirges.kaleidoscope.runtime.item.component.Components.set(item,DataComponentTypes.MAX_STACK_SIZE,1);return true;
        }catch(RuntimeException|LinkageError error){if(REPORTED.compareAndSet(false,true))org.bukkit.Bukkit.getLogger().log(java.util.logging.Level.WARNING,"[KaleidoscopeGrilling] Cannot repair a legacy oil bucket; item retained",error);return false;}
    }
}
