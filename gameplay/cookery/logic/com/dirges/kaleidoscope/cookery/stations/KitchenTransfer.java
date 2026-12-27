package com.dirges.kaleidoscope.cookery.stations;

import java.util.List;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.inventory.*;
import org.bukkit.event.inventory.InventoryMoveItemEvent;

final class KitchenTransfer {
    private static final List<BlockFace> INPUTS=List.of(BlockFace.UP,BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST);
    static Inventory inventory(Container c){
        return c instanceof Chest chest?chest.getBlockInventory():c.getInventory();
    }
    static boolean current(Block block,Inventory expected){
        return KitchenDevice.accessible(block) && matches(block.getState(false),expected);
    }
    static boolean matches(BlockState state,Inventory expected){
        return state instanceof Container live && !live.isLocked() && expected.equals(inventory(live));
    }
    static boolean movable(Block source,Inventory inv,int slot,ItemStack expected,int n,Block target,boolean push){
        if(InventoryMoveItemEvent.getHandlerList().getRegisteredListeners().length==0)return expected.equals(inv.getItem(slot));
        var virtual=Bukkit.createInventory(null,9);
        var part=expected.asQuantity(n);
        var event=new InventoryMoveItemEvent(inv,part.clone(),virtual,push);
        Bukkit.getPluginManager().callEvent(event);
        return !event.isCancelled() && part.equals(event.getItem()) && expected.equals(inv.getItem(slot))
                && KitchenDevice.accessible(target) && current(source,inv);
    }
    static void pull(Block target,MillstoneController mill){
        for(var face:INPUTS){
            Block b=target.getRelative(face);
            if(!KitchenDevice.accessible(b) || b.getType()!=Material.HOPPER
                    || !(b.getBlockData() instanceof org.bukkit.block.data.type.Hopper data)
                    || !data.isEnabled() || data.getFacing()!=face.getOppositeFace()
                    || !(b.getState(false) instanceof Hopper hopper) || hopper.isLocked()) continue;
            Inventory inv=hopper.getInventory();
            for(int i=0;i<inv.getSize();i++){
                var stack=inv.getItem(i);
                if(stack==null || stack.isEmpty())continue;
                var snapshot=stack.clone();
                int n=Math.min(8,stack.getAmount());
                var item=BukkitItemManager.instance().wrap(snapshot.asQuantity(n));
                if(!mill.canGrind(item) || !movable(b,inv,i,snapshot,n,target,true))continue;
                if(b.getType()!=Material.HOPPER || !b.getBlockData().equals(data) || !mill.acceptsHopper())return;
                inv.setItem(i,n==snapshot.getAmount()?null:snapshot.asQuantity(snapshot.getAmount()-n));
                boolean accepted=mill.feed(item,n)==n;
                if(!accepted)inv.setItem(i,snapshot);
                else return;
            }
        }
    }
    static void output(Block source,Block target,ItemStack stack){
        if(!KitchenDevice.accessible(target))target=source;
        if(target!=source && target.getState(false) instanceof Container container && !container.isLocked()
                && (container instanceof Chest || container instanceof Barrel || container instanceof Hopper
                    || container instanceof Dropper || container instanceof Dispenser)){
            Inventory dest=inventory(container);
            if(!(source.getState(false) instanceof Dispenser dispenser)){
                source.getWorld().dropItem(source.getLocation().add(.5,.5,.5),stack);
                return;
            }
            var original=dispenser.getInventory();
            var event=new InventoryMoveItemEvent(original,stack.clone(),dest,true);
            Bukkit.getPluginManager().callEvent(event);
            if(!event.isCancelled() && stack.equals(event.getItem()) && current(target,dest)){
                var remaining=dest.addItem(stack.clone());
                if(remaining.isEmpty())return;
                stack=remaining.get(0);
            }else {
                if(!current(source,original)){
                    source.getWorld().dropItem(source.getLocation().add(.5,.5,.5),stack);
                    return;
                }
                var returned=original.addItem(stack.clone());
                if(returned.isEmpty())return;
                stack=returned.get(0);
                target=source;
            }
        }
        target.getWorld().dropItem(target.getLocation().add(.5,.5,.5),stack);
    }
}
