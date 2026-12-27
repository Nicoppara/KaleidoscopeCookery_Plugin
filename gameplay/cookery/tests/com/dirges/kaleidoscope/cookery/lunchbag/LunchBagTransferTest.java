package com.dirges.kaleidoscope.cookery.lunchbag;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.momirealms.craftengine.core.item.Item;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class LunchBagTransferTest {
    private static Item stack(int size) {
        Item item=mock(Item.class);
        AtomicInteger count=new AtomicInteger(size);
        when(item.count()).thenAnswer(call -> count.get());
        when(item.maxStackSize()).thenReturn(64);
        when(item.copyWithCount(anyInt())).thenAnswer(call -> stack(call.getArgument(0)));
        doAnswer(call -> {count.addAndGet(call.getArgument(0)); return null;}).when(item).grow(anyInt());
        return item;
    }

    @Test void firstStackIsRemovedOnce() {
        var slots=new ArrayList<Item>();
        var food=stack(42);
        assertEquals(42,LunchBagTransfer.insert(slots,food));
        assertEquals(42,food.count());
        assertEquals(1,LunchBagTransfer.insert(slots,stack(1)));
        assertEquals(42,LunchBagTransfer.takeFirst(slots).count());
        assertEquals(1,LunchBagTransfer.takeFirst(slots).count());
        assertTrue(slots.isEmpty());
    }

    @Test void fullBagOnlyDebitsFreeSpaceInMatchingStack() {
        var slots=new ArrayList<Item>();
        for(int i=0;i<24;i++) slots.add(stack(62));
        var food=stack(20);
        when(slots.get(5).isSimilar(food)).thenReturn(true);
        assertEquals(2,LunchBagTransfer.insert(slots,food));
        assertEquals(64,slots.get(5).count());
        assertEquals(0,LunchBagTransfer.insert(slots,food));
        assertEquals(24,slots.size());
    }
}
