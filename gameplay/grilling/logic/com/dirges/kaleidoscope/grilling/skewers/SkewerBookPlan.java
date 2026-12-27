package com.dirges.kaleidoscope.grilling.skewers;
import com.dirges.kaleidoscope.runtime.recipe.PlayerStoragePlan;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Deductions and output share one draft; full inventory includes source recipe-compatible armor slots. */
public record SkewerBookPlan(List<ItemStack> inventory,ItemStack excess) {
    public static SkewerBookPlan craft(List<ItemStack> before,int selected,int stickSlot,SkewerBookRules.Reservation reservation,boolean creative,ItemStack output){
        if(before.size()!=41||selected<0||selected>8||stickSlot!=selected&&stickSlot!=40||!reservation.complete()||reservation.amounts().isEmpty()||before.get(stickSlot).isEmpty()||output==null||output.isEmpty()||output.getAmount()!=1)throw new IllegalArgumentException("Invalid skewer book inventory plan");
        var next=new ArrayList<>(before.stream().map(ItemStack::clone).toList());
        for(var entry:reservation.amounts().entrySet()){
            int slot=entry.getKey(),count=entry.getValue();if(slot<0||slot>=40||slot==selected||count<1||before.get(slot).getAmount()<count)throw new IllegalArgumentException("Invalid reserved ingredient");
            if(!creative)next.set(slot,before.get(slot).asQuantity(before.get(slot).getAmount()-count));
        }
        if(!creative)next.set(stickSlot,before.get(stickSlot).asQuantity(before.get(stickSlot).getAmount()-1));
        return deliver(next,selected,output);
    }
    public static SkewerBookPlan take(List<ItemStack> before,int selected,ItemStack book){
        if(before.size()!=41||selected<0||selected>8||book==null||book.isEmpty()||book.getAmount()!=1)throw new IllegalArgumentException("Invalid returned skewer book");
        return deliver(new ArrayList<>(before.stream().map(ItemStack::clone).toList()),selected,book);
    }
    private static SkewerBookPlan deliver(ArrayList<ItemStack> next,int selected,ItemStack output){
        var storage=new ArrayList<>(next.subList(0,36));storage.add(next.get(40));var delivery=PlayerStoragePlan.add(storage,selected,output);
        for(int slot=0;slot<36;slot++)next.set(slot,delivery.inventory().get(slot));next.set(40,delivery.inventory().get(36));
        return new SkewerBookPlan(List.copyOf(next),delivery.excess());
    }
}
