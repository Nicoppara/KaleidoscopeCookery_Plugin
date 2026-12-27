package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.stations.hearth.PotBehavior;
import com.dirges.kaleidoscope.cookery.stations.hearth.StockpotBehavior;
import com.dirges.kaleidoscope.cookery.stations.tea.TeapotBehavior;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KitchenAutomationTest {
    @Test void replacedOrLockedStorageCannotCompleteAPendingMove(){
        var inventory=mock(org.bukkit.inventory.Inventory.class);
        var barrel=mock(org.bukkit.block.Barrel.class);
        when(barrel.getInventory()).thenReturn(inventory);
        assertTrue(KitchenTransfer.matches(barrel,inventory));
        when(barrel.isLocked()).thenReturn(true);
        assertFalse(KitchenTransfer.matches(barrel,inventory));
        when(barrel.isLocked()).thenReturn(false);
        when(barrel.getInventory()).thenReturn(mock(org.bukkit.inventory.Inventory.class));
        assertFalse(KitchenTransfer.matches(barrel,inventory));
        assertFalse(KitchenTransfer.matches(null,inventory));
    }

    @Test void foreignRegionCannotReadStorage(){
        var block=mock(org.bukkit.block.Block.class);
        var world=mock(org.bukkit.World.class);
        when(block.getWorld()).thenReturn(world);
        try(var bukkit=mockStatic(org.bukkit.Bukkit.class)){
            assertFalse(KitchenTransfer.current(block,mock(org.bukkit.inventory.Inventory.class)));
            verify(block,never()).getState(false);
            verify(world,never()).isChunkLoaded(anyInt(),anyInt());
        }
    }

    @Test void onlyBlockAppliancesExposeNativeInputs(){
        for(var type:java.util.List.of(PotBehavior.class,StockpotBehavior.class,TeapotBehavior.class))
            assertTrue(WorldlyContainerHolder.class.isAssignableFrom(type));
        assertFalse(KitchenInlet.Target.class.isAssignableFrom(MillstoneController.class));
    }

    @Test void onlyRisingPowerPopsACoveredStockpot(){
        var pot=mock(StockpotController.class);
        doCallRealMethod().when(pot).lidSignal(anyBoolean());
        pot.lidSignal(true);
        verify(pot,never()).removeLid();
        when(pot.hasLid()).thenReturn(true);
        pot.lidSignal(false);
        pot.lidSignal(true);
        pot.lidSignal(true);
        verify(pot).removeLid();
        pot.lidSignal(false);
        pot.lidSignal(false);
        verify(pot).markLidDirty();
        pot.lidSignal(true);
        verify(pot,times(2)).removeLid();
    }

    @Test void repeatedPowerNotificationsDoNotDirtyTheShelf(){
        var shelf=mock(KitchenDevice.class);
        doCallRealMethod().when(shelf).signal(anyBoolean());
        shelf.signal(false);
        shelf.signal(false);
        verify(shelf,never()).dirty();
        shelf.powered=true;
        shelf.signal(true);
        verify(shelf,never()).dirty();
        shelf.signal(false);
        shelf.signal(false);
        verify(shelf,times(1)).dirty();
        assertFalse(shelf.powered);
    }
}
