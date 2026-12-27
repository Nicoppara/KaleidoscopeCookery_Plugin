package net.kaleidoscope.lib.api.inventory;

import java.util.*;
import java.util.function.BooleanSupplier;
import org.bukkit.Material;
import org.bukkit.inventory.*;

/** Pure planning and guarded slot commits, shared across every module. */
public final class InventoryTransactions {
    public record Plan(List<ItemStack> inventory,List<ItemStack> excess) {
        public Plan {inventory=inventory.stream().map(InventoryTransactions::copy).toList();excess=excess.stream().map(InventoryTransactions::copy).toList();}
        @Override public List<ItemStack> inventory(){return inventory.stream().map(InventoryTransactions::copy).toList();}
        @Override public List<ItemStack> excess(){return excess.stream().map(InventoryTransactions::copy).toList();}
    }
    private InventoryTransactions() { }
    public static boolean empty(ItemStack item){return item==null||item.getAmount()<1||item.isEmpty();}
    public static ItemStack copy(ItemStack item){return empty(item)?new ItemStack(Material.AIR):item.clone();}
    public static Plan plan(List<ItemStack> before,int selected,List<ItemStack> outputs,int chargedSlot,boolean creative){
        if(before.size()!=41||selected<0||selected>8||chargedSlot!=-1&&chargedSlot!=selected&&chargedSlot!=40)throw new IllegalArgumentException("Expected full player inventory and an optional charged hand");
        var next = new ArrayList<>(before);
        if(chargedSlot!=-1&&!creative){if(empty(next.get(chargedSlot)))throw new IllegalArgumentException("Missing charged container");next.set(chargedSlot,next.get(chargedSlot).asQuantity(next.get(chargedSlot).getAmount()-1));}
        var storage=new ArrayList<>(next.subList(0,36));storage.add(next.get(40));var excess=new ArrayList<ItemStack>();
        for (var output : outputs) {
            if (output == null) throw new IllegalArgumentException("Missing output");
            if (empty(output)) continue;
            var remainder = PlayerStoragePlan.addToStorage(storage, selected, output);
            if (!empty(remainder)) excess.add(remainder);
        }
        for (int slot = 0; slot < 36; slot++) next.set(slot, storage.get(slot));
        next.set(40, storage.get(36));
        return new Plan(next, excess);
    }
    public static List<ItemStack> snapshot(PlayerInventory inventory){var result=new ArrayList<ItemStack>(41);for(int slot=0;slot<41;slot++){var item=inventory.getItem(slot);result.add(item==null?new ItemStack(Material.AIR):item.clone());}return List.copyOf(result);}
    public static boolean same(List<ItemStack> first,List<ItemStack> second){
        if(first.size()!=second.size())return false;
        for(int slot=0;slot<first.size();slot++)if(!sameItem(first.get(slot),second.get(slot)))return false;
        return true;
    }
    public static boolean matches(PlayerInventory inventory, List<ItemStack> expected) {
        if (expected.size() != 41) return false;
        for (int slot = 0; slot < 41; slot++) {
            if (!sameItem(inventory.getItem(slot), expected.get(slot))) return false;
        }
        return true;
    }
    private static boolean sameItem(ItemStack first,ItemStack second){
        if(first==second)return true;
        // A consumed zero-count native handle differs from the empty mirror returned by the inventory.
        return empty(first) ? empty(second) : first.equals(second);
    }
    public static void commitInventory(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned){
        if(before.size()!=41||after.size()!=41||!owned.getAsBoolean())throw new IllegalStateException("Output inventory commit requires its owner region");
        if(!matches(inventory,before))throw new IllegalStateException("Output inventory changed before commit");var applied=new ArrayList<Integer>();
        try{for(int slot=0;slot<41;slot++)if(!sameItem(before.get(slot),after.get(slot))){if(!owned.getAsBoolean())throw new IllegalStateException("Output inventory owner changed");if(!sameItem(inventory.getItem(slot),before.get(slot)))throw new IllegalStateException("Output inventory slot changed during commit");applied.add(slot);inventory.setItem(slot,copy(after.get(slot)));}}
        catch(RuntimeException failure){try{rollback(inventory,before,after,owned,applied);}catch(RuntimeException rollback){failure.addSuppressed(rollback);}throw failure;}
    }
    public static boolean commitSource(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned,BooleanSupplier source){
        commitInventory(inventory,before,after,owned);var changed=new ArrayList<Integer>();for(int slot=0;slot<41;slot++)if(!sameItem(before.get(slot),after.get(slot)))changed.add(slot);
        try{if(!owned.getAsBoolean())throw new IllegalStateException("Output lost inventory owner before source commit");if(source.getAsBoolean())return true;}
        catch(RuntimeException failure){try{rollback(inventory,before,after,owned,changed);}catch(RuntimeException rollback){failure.addSuppressed(rollback);}throw failure;}
        rollback(inventory,before,after,owned,changed);return false;
    }
    private static void rollback(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned,List<Integer> changed){
        RuntimeException failure=null;for(int slot:changed.reversed())if(owned.getAsBoolean())try{var current=inventory.getItem(slot);if(current==null)current=new ItemStack(Material.AIR);if(sameItem(current,after.get(slot)))inventory.setItem(slot,copy(before.get(slot)));}catch(RuntimeException error){if(failure==null)failure=error;else failure.addSuppressed(error);}if(failure!=null)throw failure;
    }
}
