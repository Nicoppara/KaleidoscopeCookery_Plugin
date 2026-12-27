package com.dirges.kaleidoscope.grilling.rack;

import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

public final class AdvancedRackItemBehavior extends com.dirges.kaleidoscope.runtime.block.GuardedBlockItemBehavior {
    private final com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin plugin;
    public AdvancedRackItemBehavior(com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin plugin){super(Key.of(AdvancedRackData.ID),Key.of(AdvancedRackData.ID));this.plugin=plugin;}
    @Override public InteractionResult place(BlockPlaceContext context) {
        var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        if(!Bukkit.isOwnedByCurrentRegion(new Location(world,pos.x(),pos.y(),pos.z()))||context.getPlayer()!=null&&!Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Player)context.getPlayer().platformPlayer()))return InteractionResult.FAIL;
        try{AdvancedRackData.read(((ItemStack)context.getItem().platformItem()).asOne());}catch(IllegalArgumentException invalid){return InteractionResult.FAIL;}
        var result=super.place(context);
        if(result.success()&&context.getPlayer()!=null&&world.isChunkLoaded(pos.x()>>4,pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)){
            var state=net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
            if(state!=null&&state.owner().value().id().asString().equals(AdvancedRackData.ID))plugin.advancements().award((org.bukkit.entity.Player)context.getPlayer().platformPlayer(),"neat_and_orderly");
        }
        return result;
    }
}
