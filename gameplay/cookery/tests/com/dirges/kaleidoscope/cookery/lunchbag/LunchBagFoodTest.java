package com.dirges.kaleidoscope.cookery.lunchbag;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class LunchBagFoodTest {
    private Item stack(String base,String id) {
        var item=mock(Item.class);
        when(item.id()).thenReturn(Key.of(id));
        when(item.vanillaId()).thenReturn(Key.of("minecraft:"+base));
        return item;
    }
    @Test void foodDoesNotRequireJsonSerialization() {
        for (var base : new String[]{"apple","paper"}) {
            var item=stack(base,base.equals("apple")?"minecraft:apple":"custom:dish");
            when(item.hasComponent(DataComponentKeys.FOOD)).thenReturn(true);
            assertTrue(LunchBagFood.accepts(item));
        }
    }
    @Test void useAnimationAndPotionMaterialDoNotGrantAdmission() {
        for (var base : new String[]{"nether_brick","paper","potion"}) {
            var item=stack(base,"custom:use_item");
            when(item.hasComponent(DataComponentKeys.CONSUMABLE)).thenReturn(true);
            assertFalse(LunchBagFood.accepts(item));
        }
    }
    @Test void primaryClickCannotBypassTheRightClickFilter() {
        var left=org.bukkit.event.inventory.ClickType.LEFT;
        assertTrue(LunchBagSlots.blocksVanillaInsert(left,true,true));
        assertFalse(LunchBagSlots.blocksVanillaInsert(left,true,false));
        assertFalse(LunchBagSlots.blocksVanillaInsert(left,false,true));
        assertFalse(LunchBagSlots.blocksVanillaInsert(org.bukkit.event.inventory.ClickType.SHIFT_LEFT,true,true));
    }
    @Test void potionAndContainers() {
        assertTrue(LunchBagFood.accepts(stack("potion","minecraft:potion")));
        assertFalse(LunchBagFood.accepts(stack("stone","minecraft:stone")));
        for (var base : new String[]{"bundle","red_bundle","blue_shulker_box"}) {
            var item=stack(base,"custom:bag");
            when(item.hasComponent(DataComponentKeys.FOOD)).thenReturn(true);
            assertFalse(LunchBagFood.accepts(item));
        }
    }
}
