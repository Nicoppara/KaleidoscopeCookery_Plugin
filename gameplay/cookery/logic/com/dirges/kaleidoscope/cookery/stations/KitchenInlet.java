package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.interaction.DropUtils;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.world.inventory.BukkitWorldlyStorageContainer;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Input-only CE container. The native hopper owns cooldown, move events and source accounting. */
public final class KitchenInlet implements InventoryHolder {
    public interface Target {
        Object inlet();
        boolean acceptsHopper(Item item);
        boolean insertHopper(Item item);
    }

    public static <T extends BlockEntityController & Target> Object lookup(Object[] args,Class<T> type,int index){
        var level=LevelProxy.INSTANCE.getWorld(args[1]);
        var pos=LocationUtils.fromBlockPos(args[2]);
        if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(level,pos.x()>>4,pos.z()>>4))return null;
        var world=BukkitAdaptor.adapt(level).storageWorld();
        if(world==null)return null;
        var entity=world.getBlockEntityAtIfLoaded(pos,false);
        if(entity==null || !entity.isValid())return null;
        var controller=entity.controller.get(type,index);
        return controller==null?null:controller.inlet();
    }

    final Object handle;
    private final Inventory inventory;
    <T extends BlockEntityController & Target> KitchenInlet(T target){
        var entity=target.blockEntity();
        var port=new BukkitWorldlyStorageContainer(this,1,true,false){
            @Override public WorldPosition position(){
                return new WorldPosition(entity.world.world(),entity.pos.x(),entity.pos.y(),entity.pos.z());
            }
            @Override public boolean canPlaceItem(int slot,Item item){
                return slot==0 && entity.isValid() && !item.isEmpty() && target.acceptsHopper(item);
            }
            @Override public boolean canPlaceItemThroughFace(int slot,Item item,Direction face){
                // Vanilla already ran canPlaceItem, including recipe validation.
                return slot==0 && face!=Direction.DOWN;
            }
            @Override public void setItem(int slot,Item item){
                if(slot!=0 || item.isEmpty())return;
                // Some servers move multiple items per operation. Never discard an excess stack.
                int remaining=item.count();
                while(remaining>0 && entity.isValid() && target.insertHopper(item.copyWithCount(1)))remaining--;
                if(remaining>0)DropUtils.dropAtCenter(entity,item.copyWithCount(remaining));
            }
        };
        port.setMaxStackSize(1);
        handle=CraftEngine.instance().platform().createContainer(port);
        inventory=CraftInventoryProxy.INSTANCE.newInstance(handle);
    }
    @Override public Inventory getInventory(){return inventory;}
}
