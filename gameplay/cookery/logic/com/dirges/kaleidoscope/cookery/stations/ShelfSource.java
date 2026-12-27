package com.dirges.kaleidoscope.cookery.stations;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.event.inventory.InventoryType;

final class ShelfSource {
    private ShelfSource() {}

    // side points from shelf to source. A furnace above exposes its bottom.
    static boolean canExtract(InventoryType type, BlockFace side, int slot, Material material) {
        return switch(type) {
            case CHEST, BARREL, HOPPER, DISPENSER, DROPPER, SHULKER_BOX, CRAFTER -> true;
            case FURNACE, BLAST_FURNACE, SMOKER -> furnace(side,slot,material);
            case BREWING -> side==BlockFace.DOWN ? slot==3 && material==Material.GLASS_BOTTLE
                    : slot<3 || slot==4 || (slot==3 && material==Material.GLASS_BOTTLE);
            default -> false;
        };
    }
    static boolean furnace(BlockFace side,int slot,Material material){
        if(side==BlockFace.UP)return slot==2 || (slot==1 && material==Material.BUCKET);
        if(side==BlockFace.DOWN)return slot==0;
        return slot==1;
    }
}
