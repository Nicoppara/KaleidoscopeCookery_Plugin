package com.dirges.kaleidoscope.runtime.util;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.kaleidoscope.lib.api.inventory.InventoryTransactions;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Legacy calls retain CE generation guards; Lib owns the inventory transaction. */
public final class PreparedPlayerOutput {
    private PreparedPlayerOutput() { }
    public record Plan(List<ItemStack> inventory,List<ItemStack> excess) { }
    private static BooleanSupplier guard(AddonPlugin plugin,BooleanSupplier valid){
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        return ()->plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!CraftEngine.instance().isReloading()&&valid.getAsBoolean();
    }
    public static Plan plan(List<ItemStack> before,int selected,List<ItemStack> outputs,int chargedSlot,boolean creative){var plan=InventoryTransactions.plan(before,selected,outputs,chargedSlot,creative);return new Plan(plan.inventory(),plan.excess());}
    public static boolean claim(Player player,List<ItemStack> outputs,AddonPlugin plugin,BooleanSupplier valid,BooleanSupplier commit){return plugin.context().inventories().claim(player,outputs,guard(plugin,valid),commit);}
    public static boolean exchange(Player player,EquipmentSlot hand,ItemStack output,AddonPlugin plugin,BooleanSupplier valid,BooleanSupplier commit){return plugin.context().inventories().exchange(player,hand,output,guard(plugin,valid),commit);}
    public static boolean consume(Player player,EquipmentSlot hand,List<ItemStack> outputs,AddonPlugin plugin,BooleanSupplier valid,BooleanSupplier commit){return plugin.context().inventories().consume(player,hand,outputs,true,guard(plugin,valid),commit);}
    public static boolean replaceHand(Player player,EquipmentSlot hand,ItemStack expected,ItemStack replacement,List<ItemStack> outputs,AddonPlugin plugin,BooleanSupplier valid,BooleanSupplier commit){return plugin.context().inventories().replaceHand(player,hand,expected,replacement,outputs,guard(plugin,valid),commit);}
    public static boolean replaceHands(Player player,ItemStack main,ItemStack off,ItemStack nextMain,ItemStack nextOff,List<ItemStack> outputs,AddonPlugin plugin,BooleanSupplier valid,BooleanSupplier commit){return plugin.context().inventories().replaceHands(player,main,off,nextMain,nextOff,outputs,guard(plugin,valid),commit);}
    public static boolean exchangeInventory(Player player,List<ItemStack> expected,List<ItemStack> replacement,List<ItemStack> outputs,AddonPlugin plugin,BooleanSupplier valid,BooleanSupplier commit){return plugin.context().inventories().exchangeInventory(player,expected,replacement,outputs,guard(plugin,valid),commit);}

    public static List<ItemStack> snapshot(PlayerInventory inventory){return InventoryTransactions.snapshot(inventory);}
    public static boolean same(List<ItemStack> first,List<ItemStack> second){return InventoryTransactions.same(first,second);}
    public static void commitInventory(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned){InventoryTransactions.commitInventory(inventory,before,after,owned);}
    public static boolean commitSource(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned,BooleanSupplier commit){return InventoryTransactions.commitSource(inventory,before,after,owned,commit);}
}
