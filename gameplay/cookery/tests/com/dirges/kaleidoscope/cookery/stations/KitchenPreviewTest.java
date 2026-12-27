package com.dirges.kaleidoscope.cookery.stations;

import java.util.Optional;
import net.momirealms.craftengine.core.item.Item;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class KitchenPreviewTest {
    @Test void staleDisplayUsesItemModelWithoutModule() {
        Item item = mock(Item.class);
        when(item.itemModel()).thenReturn(Optional.of("minecraft:apple"));
        assertEquals("minecraft:apple", KitchenPreview.clientModel(item));
        when(item.itemModel()).thenReturn(Optional.empty());
        assertEquals("", KitchenPreview.clientModel(item));
        assertEquals("", KitchenPreview.clientModel(null));
    }
}
