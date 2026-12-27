package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.tavern.signage.TextBoards;
import com.dirges.kaleidoscope.tavern.signage.SandwichBoardItemBehavior;
import net.momirealms.craftengine.bukkit.api.event.FurniturePlaceEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import org.bukkit.event.*;

public final class BoardAnchorEvents implements Listener {
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void breaking(FurnitureBreakEvent event){
        var id=event.furniture().id();
        if(!id.namespace().equals("kaleidoscope_tavern") || !id.value().endsWith("_sandwich_board"))return;
        var board=TextBoards.board(event.furniture());
        if(board!=null&&board.suppressFurnitureDrop())event.setDropItems(false);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void placing(FurniturePlaceEvent event){
        if(!SandwichBoardItemBehavior.placing())return;var board=TextBoards.board(event.furniture());if(board==null)return;
        if(!board.stageAnchor())event.setCancelled(true);
    }
}
