package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.rack.AdvancedRackData.Contents;
import com.dirges.kaleidoscope.grilling.rack.RackBindings.Binding;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class AdvancedRackTransactions {
    public record Borrowed(int slot,ItemStack item) { }
    private record Change(AdvancedRackController rack, Contents before, Contents after) {
        boolean preflight() {
            if (!rack.matches(before)) return false;
            var modified = new HashMap<Integer, ItemStack>();
            for (int slot = 0; slot < before.items().size(); slot++) {
                ItemStack item = after.items().get(slot);
                if (!item.equals(before.items().get(slot))) modified.put(slot, item);
            }
            return modified.isEmpty() || rack.preflight(modified);
        }

        void rollback() {
            if (rack.matches(after)) rack.applyDraft(after, before);
        }
    }

    private AdvancedRackTransactions(){ }
    private static List<ItemStack> inventory(Player player) {
        ItemStack[] slots = player.getInventory().getStorageContents();
        var snapshot = new ArrayList<ItemStack>(slots.length);
        for (ItemStack item : slots) snapshot.add(item == null ? ItemStack.empty() : item.clone());
        return snapshot;
    }

    // Compare live slots without cloning another inventory. During rollback each
    // slot must still match either the original or our attempted write.
    static boolean matchesStorage(ItemStack[] slots, List<ItemStack> before, List<ItemStack> after) {
        if (slots.length != before.size() || (after != null && slots.length != after.size())) return false;
        for (int i = 0; i < slots.length; i++) {
            ItemStack item = slots[i] == null ? ItemStack.empty() : slots[i];
            if (!item.equals(before.get(i)) && (after == null || !item.equals(after.get(i)))) return false;
        }
        return true;
    }

    private static Contents draft(Contents before,List<ItemStack> items){var filters=new ArrayList<>(before.filters());for(int i=0;i<9;i++)if(filters.get(i).isEmpty()&&!items.get(i).isEmpty())filters.set(i,items.get(i).asOne());return new Contents(items,filters);}
    private static boolean fits(AdvancedRackController rack,int slot,ItemStack item,Contents before){return slot>=0&&slot<9&&rack.accepts(slot,item)&&RackStackTransfers.room(before.items().get(slot),item)>=item.getAmount();}
    private static boolean commit(Player player, List<ItemStack> before, List<ItemStack> after, List<Change> changes) {
        for (Change change : changes) {
            if (!change.preflight()) return false;
        }
        if (!Bukkit.isOwnedByCurrentRegion(player)) return false;
        var inventory = player.getInventory();
        if (!matchesStorage(inventory.getStorageContents(), before, null)) return false;

        var applied = new ArrayList<Change>(changes.size());
        try {
            for (Change change : changes) {
                if (RackStackTransfers.same(change.before.items(), change.after.items())) continue;
                change.rack.applyDraft(change.before, change.after);
                applied.add(change);
            }
            if (!RackStackTransfers.same(before, after)) {
                inventory.setStorageContents(after.toArray(ItemStack[]::new));
            }
            return true;
        } catch (RuntimeException failure) {
            for (Change change : applied.reversed()) change.rollback();
            if (Bukkit.isOwnedByCurrentRegion(player)
                    && matchesStorage(inventory.getStorageContents(), before, after)) {
                inventory.setStorageContents(before.toArray(ItemStack[]::new));
            }
            throw failure;
        }
    }

    public static boolean swap(Player player,AdvancedRackController rack,int compartment,AdvancedRackController previous,Binding binding) {
        if(!rack.accessible(player)||compartment<0||compartment>=9)return false;
        int selected=player.getInventory().getHeldItemSlot();if(!Objects.equals(binding,RackBindings.get(player,selected)))return false;
        var current = rack.contents();
        ItemStack requested = current.items().get(compartment);
        if (requested.isEmpty()) return false;
        var before = inventory(player);
        var after = new ArrayList<>(before);
        var next = new ArrayList<>(current.items());
        ItemStack held = before.get(selected);
        var changes=new ArrayList<Change>();boolean sound=true;
        if(!held.isEmpty()&&held.isSimilar(requested)) {
            var merged=RackStackTransfers.merge(held,requested);after.set(selected,merged.stored());next.set(compartment,merged.remainder());sound=merged.moved()>0;
        } else {
            AdvancedRackController returned=null;Contents returnBefore=null;int returnSlot=-1;
            if(!held.isEmpty()&&binding!=null&&previous!=null&&previous.accessible(player)&&binding.pointsTo(previous.location().getWorld().getUID(),previous.pos())&&(previous!=rack||binding.slot()!=compartment)) {
                var candidate=previous==rack?current:previous.contents();if(fits(previous,binding.slot(),held,candidate)){returned=previous;returnBefore=candidate;returnSlot=binding.slot();}
            }
            if(!held.isEmpty()&&returned==null)for(int slot=0;slot<9;slot++)if(slot!=compartment&&!current.filters().get(slot).isEmpty()&&fits(rack,slot,held,current)){returned=rack;returnBefore=current;returnSlot=slot;break;}
            next.set(compartment,requested.asQuantity(0));
            if(!held.isEmpty()) {
                if(returned!=null) {
                    var returnNext=returned==rack?next:new ArrayList<>(returnBefore.items());var merged=RackStackTransfers.merge(returnNext.get(returnSlot),held);returnNext.set(returnSlot,merged.stored());
                    if(returned!=rack)changes.add(new Change(returned,returnBefore,draft(returnBefore,returnNext)));
                } else {
                    var stored=RackStackTransfers.stow(before,selected,held);if(stored==null)return false;after=new ArrayList<>(stored);
                }
            }
            after.set(selected,requested.clone());
        }
        changes.add(new Change(rack,current,draft(current,next)));if(!commit(player,before,after,changes))return false;
        RackBindings.set(player,selected,new Binding(player.getWorld().getUID(),rack.pos().asLong(),compartment));
        if(sound)rack.playPickupSound();return true;
    }
    public static boolean deposit(Player player,AdvancedRackController rack) {
        if(!rack.accessible(player))return false;var before=inventory(player);var after=new ArrayList<>(before);var current=rack.contents();var next=new ArrayList<>(current.items());var nextFilters=new ArrayList<>(current.filters());var clear=new ArrayList<Integer>();
        for(int hotbar=0;hotbar<9;hotbar++) {
            var binding=RackBindings.get(player,hotbar);var item=after.get(hotbar);
            if(item.isEmpty()||binding==null||!binding.pointsTo(player.getWorld().getUID(),rack.pos())||!rack.accepts(binding.slot(),item))continue;
            var merged=RackStackTransfers.merge(next.get(binding.slot()),item);if(merged.moved()==0)continue;
            next.set(binding.slot(),merged.stored());if(nextFilters.get(binding.slot()).isEmpty())nextFilters.set(binding.slot(),item.asOne());after.set(hotbar,merged.remainder());clear.add(hotbar);
        }
        for(int playerSlot=0;playerSlot<36;playerSlot++) {
            var item=after.get(playerSlot);if(item.isEmpty()||playerSlot<9&&!clear.contains(playerSlot)&&RackBindings.get(player,playerSlot)!=null)continue;
            for(int slot=0;slot<9;slot++)if(!nextFilters.get(slot).isEmpty()&&rack.accepts(slot,item)) {
                var merged=RackStackTransfers.merge(next.get(slot),item);if(merged.moved()==0)continue;
                next.set(slot,merged.stored());after.set(playerSlot,merged.remainder());break;
            }
        }
        if(RackStackTransfers.same(before,after)||!commit(player,before,after,List.of(new Change(rack,current,draft(current,next)))))return false;
        for(int hotbar:clear)RackBindings.clear(player,hotbar);rack.playPlaceSound();return true;
    }
    public static Borrowed borrow(AdvancedRackController rack,java.util.function.Predicate<ItemStack> predicate,boolean simulate) {
        if(!rack.valid())return null;var before=rack.contents();
        for(int slot=0;slot<9;slot++) {
            var item=before.items().get(slot);if(item.isEmpty()||!predicate.test(item.clone()))continue;if(!rack.matches(before))return null;
            var result=new Borrowed(slot,item.asOne());if(simulate)return result;
            var next=new ArrayList<>(before.items());next.set(slot,item.asQuantity(item.getAmount()-1));rack.applyDraft(before,draft(before,next));
            rack.playPickupSound();return result;
        }
        return null;
    }
    public static boolean returnBorrowed(AdvancedRackController rack,int preferred,ItemStack returned,boolean simulate) {
        if(!rack.valid()||returned.isEmpty())return false;var before=rack.contents();
        for(int index=-1;index<9;index++) {
            int slot=index<0?preferred:index;if(slot<0||slot>=9||index>=0&&slot==preferred||!fits(rack,slot,returned,before))continue;
            var merged=RackStackTransfers.merge(before.items().get(slot),returned);boolean accepted=rack.preflight(Map.of(slot,merged.stored()));if(!rack.matches(before))return false;if(!accepted)continue;
            if(!simulate){var next=new ArrayList<>(before.items());next.set(slot,merged.stored());rack.applyDraft(before,draft(before,next));rack.playPlaceSound();}return true;
        }
        return false;
    }
}
