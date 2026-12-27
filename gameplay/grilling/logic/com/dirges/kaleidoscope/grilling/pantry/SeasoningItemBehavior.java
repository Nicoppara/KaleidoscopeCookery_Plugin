package com.dirges.kaleidoscope.grilling.pantry;

import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.core.item.behavior.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.block.*;

public final class SeasoningItemBehavior extends ItemBehavior implements FurnitureItem {
    private final FurnitureItemBehavior placement;
    private final boolean pending;
    public SeasoningItemBehavior(FurnitureItemBehavior placement,boolean pending){this.placement=placement;this.pending=pending;}
    @Override public Key furniture(){return placement.furniture();}
    @Override public InteractionResult useOnBlock(UseOnContext context){
        if(context.getClickedFace().stepY()!=1||pending&&!context.isSecondaryUseActive())return InteractionResult.PASS;
        var pos=context.getClickedPos();
        var world=(org.bukkit.World)context.getLevel().platformWorld();
        if(!world.getBlockAt(pos.x(),pos.y(),pos.z()).getBlockData().isFaceSturdy(BlockFace.UP,BlockSupport.FULL))return InteractionResult.FAIL;
        return placement.place(context);
    }
}
