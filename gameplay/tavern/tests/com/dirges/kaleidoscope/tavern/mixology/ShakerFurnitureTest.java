package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShakerFurnitureTest {
    @Test void missingAnimationFallsBackToTheFullModelAndReturnsToIdle() {
        var idle=mock(Item.class);
        var frame=mock(Item.class);
        var base=Key.of("kaleidoscope_tavern:shaker");
        var put=Key.of("show:kaleidoscope_tavern/shaker/put_1");
        try(var items=mockStatic(Item.class)){
            var held=mock(Item.class);
            items.when(()->Item.byId(base)).thenReturn(held);
            assertSame(held,ShakerElement.frame(0));
            items.when(()->Item.byId(Key.of("show:kaleidoscope_tavern/shaker/idle"))).thenReturn(idle);
            assertSame(held,ShakerElement.emptyShaker());
            items.when(()->Item.byId(put)).thenReturn(frame);
            assertSame(idle,ShakerElement.frame(-1));
            assertSame(idle,ShakerElement.frame(0));
            assertSame(frame,ShakerElement.frame(1));
            assertSame(idle,ShakerElement.frame(2));
            assertSame(idle,ShakerElement.frame(8));
        }
    }

    @Test void pickIgnoresAnimatedSourceAndUnloadedFurniture() {
        var plugin=mock(KaleidoscopeTavernPlugin.class);
        var shaker=mock(ShakerController.class);
        var collider=mock(BukkitFurniture.class);
        var empty=mock(Item.class);
        when(plugin.isEnabled()).thenReturn(true);
        when(collider.isValid()).thenReturn(true);
        when(shaker.itemToPickup()).thenReturn(empty);
        var proxy=new DrinkFurniture.Proxy(collider);
        new DrinkFurniture(shaker,plugin).attach(collider,proxy);
        assertSame(empty,proxy.getItemToPickup(null,null));
        proxy.onUnload();
        assertNull(proxy.getItemToPickup(null,null));
        verify(shaker,times(1)).itemToPickup();
        verify(collider,never()).sourceItem();
    }
}
