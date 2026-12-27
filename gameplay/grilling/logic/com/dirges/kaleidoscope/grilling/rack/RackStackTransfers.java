package com.dirges.kaleidoscope.grilling.rack;

import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Plans only: callers validate both inventories before committing on their shared owning region. */
public final class RackStackTransfers {
    public record Merge(ItemStack stored,ItemStack remainder,int moved) { }
    private RackStackTransfers(){ }
    public static int room(ItemStack stored,ItemStack incoming){return incoming.isEmpty()||!stored.isEmpty()&&!stored.isSimilar(incoming)?0:Math.max(0,incoming.getMaxStackSize()-(stored.isEmpty()?0:stored.getAmount()));}
    public static Merge merge(ItemStack stored,ItemStack incoming) {
        int move=Math.min(Math.max(0,incoming.getAmount()),room(stored,incoming));
        return new Merge(move==0?stored.clone():incoming.asQuantity((stored.isEmpty()?0:stored.getAmount())+move),incoming.asQuantity(incoming.getAmount()-move),move);
    }
    public static List<ItemStack> stow(List<ItemStack> inventory,int excluded,ItemStack stack) {
        if(inventory.size()!=36||excluded<0||excluded>=9)throw new IllegalArgumentException("Expected a player storage inventory and selected hotbar cell");
        var next = new ArrayList<ItemStack>(inventory.size());
        for (ItemStack item : inventory) next.add(item.clone());
        ItemStack remaining = stack.clone();
        for(int pass=0;pass<2&&!remaining.isEmpty();pass++)for(int slot=0;slot<36&&!remaining.isEmpty();slot++) {
            var stored=next.get(slot);if(slot==excluded||stored.isEmpty()!=(pass==1))continue;
            int moved = Math.min(remaining.getAmount(), room(stored, remaining));
            if (moved <= 0) continue;
            next.set(slot, remaining.asQuantity((stored.isEmpty() ? 0 : stored.getAmount()) + moved));
            remaining.setAmount(remaining.getAmount() - moved);
        }
        return remaining.isEmpty()?List.copyOf(next):null;
    }
    public static boolean unchanged(List<ItemStack> snapshot, ItemStack[] slots, ItemStack offHand) {
        if (snapshot.size() != slots.length + (offHand == null ? 0 : 1)) return false;
        for (int i = 0; i < slots.length; i++) {
            var expected = snapshot.get(i);
            if (slots[i] == null ? !expected.isEmpty() : !expected.equals(slots[i])) return false;
        }
        return offHand == null || snapshot.getLast().equals(offHand);
    }

    public static boolean same(List<ItemStack> first,List<ItemStack> second){if(first.size()!=second.size())return false;for(int i=0;i<first.size();i++)if(!first.get(i).equals(second.get(i)))return false;return true;}
}
