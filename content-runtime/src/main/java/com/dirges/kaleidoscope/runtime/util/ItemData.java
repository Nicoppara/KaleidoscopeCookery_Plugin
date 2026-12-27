package com.dirges.kaleidoscope.runtime.util;

import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;

public final class ItemData {
    private ItemData() { }
    public static void edit(ItemStack stack,Consumer<PersistentDataContainer> action){stack.editMeta(meta->action.accept(meta.getPersistentDataContainer()));}
    public static Component name(ItemStack stack){
        var meta=stack.getItemMeta();if(meta!=null){if(meta.hasDisplayName())return meta.displayName();if(meta.hasItemName())return meta.itemName();}
        return Component.translatable(stack.translationKey());
    }
    public static boolean owned(org.bukkit.World world,int minX,int minZ,int maxX,int maxZ){
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(world,x,z))return false;return true;
    }
}
