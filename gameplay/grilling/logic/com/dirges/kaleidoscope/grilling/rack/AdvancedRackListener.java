package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.pantry.OilPressApi;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import java.util.*;

/** Native nine-cell storage does the transfers; guards supply source slot/filter semantics. */
public final class AdvancedRackListener implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    public AdvancedRackListener(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    private static AdvancedRackController rack(Inventory inventory){var holder=inventory.getHolder(false);return holder instanceof AdvancedRackController value?value:holder instanceof AdvancedRackMenuView view?view.rack():null;}
    private static boolean allowed(AdvancedRackController rack,Player player){return rack.accessible(player)&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,rack.location());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void open(InventoryOpenEvent event){var rack=rack(event.getInventory());if(rack!=null&&(!(event.getPlayer() instanceof Player player)||!allowed(rack,player)))event.setCancelled(true);}
    @EventHandler public void close(InventoryCloseEvent event){var rack=rack(event.getInventory());if(rack!=null&&event.getPlayer() instanceof Player player)rack.closeSound(player,event.getView());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void click(InventoryClickEvent event) {
        var rack=rack(event.getInventory());if(rack==null)return;
        if(!(event.getWhoClicked() instanceof Player player)||!allowed(rack,player)||event instanceof InventoryCreativeEvent){event.setCancelled(true);return;}
        int raw=event.getRawSlot();if(raw<0)return;
        if(raw>=event.getInventory().getSize()) {
            if(event.isShiftClick()){event.setCancelled(true);rack.insertFromPlayer(player,event.getSlot());}
            return;
        }
        int slot=rack.logicalSlot(event.getInventory(),raw);
        if(slot<0){event.setCancelled(true);if(event.getInventory().getHolder(false) instanceof AdvancedRackMenuView){
            if(raw==RackMenuSlots.DEPOSIT&&event.getClick()==ClickType.LEFT){var view=event.getView();net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->{if(player.getOpenInventory()==view&&allowed(rack,player))AdvancedRackTransactions.deposit(player,rack);},null);}
            int filter=RackMenuSlots.filter(raw);if(filter>=0&&event.getCursor().isEmpty()&&(event.getClick()==ClickType.LEFT||event.getClick()==ClickType.RIGHT))rack.clearFilter(filter);
        }return;}
        ItemStack incoming=switch(event.getAction()) {
            case PLACE_ALL,PLACE_ONE,PLACE_SOME,SWAP_WITH_CURSOR->event.getCursor();
            case HOTBAR_SWAP,HOTBAR_MOVE_AND_READD->event.getHotbarButton()>=0?player.getInventory().getItem(event.getHotbarButton()):player.getInventory().getItemInOffHand();
            default->ItemStack.empty();
        };
        if(incoming!=null&&!incoming.isEmpty()&&!rack.preflight(Map.of(slot,incoming.asQuantity(incoming.getMaxStackSize())))){event.setCancelled(true);return;}
        var current=event.getCurrentItem();if((current==null||current.isEmpty())&&event.getCursor().isEmpty()&&(event.getClick()==ClickType.LEFT||event.getClick()==ClickType.RIGHT)){event.setCancelled(true);rack.clearFilter(slot);}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void drag(InventoryDragEvent event) {
        var rack=rack(event.getInventory());if(rack==null)return;
        if(!(event.getWhoClicked() instanceof Player player)||!allowed(rack,player)){event.setCancelled(true);return;}
        var changes=new HashMap<Integer,ItemStack>();for(var entry:event.getNewItems().entrySet())if(entry.getKey()<event.getInventory().getSize()){int slot=rack.logicalSlot(event.getInventory(),entry.getKey());if(slot<0){event.setCancelled(true);return;}changes.put(slot,entry.getValue());}
        if(!changes.isEmpty()&&!rack.preflight(changes))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void breaking(BlockBreakEvent event) {
        var block=event.getBlock();var state=CraftEngineBlocks.getCustomBlockState(block);if(state==null||!state.owner().value().id().asString().equals(AdvancedRackData.ID))return;
        var rack=OilPressApi.controller(block.getLocation(),AdvancedRackController.class);if(rack==null)return;
        rack.suppressDrops(!event.isDropItems()||event.getPlayer().getGameMode()==GameMode.CREATIVE);
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,block.getLocation(),task->rack.suppressDrops(false));
    }
}
