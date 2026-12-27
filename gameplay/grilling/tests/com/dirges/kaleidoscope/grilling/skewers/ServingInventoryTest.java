package com.dirges.kaleidoscope.grilling.skewers;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.bukkit.inventory.ItemStack;

class ServingInventoryTest {
    private static final class Stack extends ItemStack {
        private final int count;
        private final String kind;
        Stack(String kind, int count) { this.kind = kind; this.count = count; }
        @Override public int getAmount() { return count; }
        @Override public boolean isEmpty() { return count == 0; }
        @Override public int getMaxStackSize() { return 64; }
        @Override public boolean isSimilar(ItemStack other) { return other instanceof Stack s && kind.equals(s.kind); }
        @Override public ItemStack asQuantity(int amount) { return new Stack(kind, amount); }
        @Override public ItemStack asOne() { return asQuantity(1); }
        @Override public ItemStack clone() { return asQuantity(count); }
    }

    @Test void mergeOtherHandFirstThenFillLastStorageSlot() {
        var slots = new ArrayList<ItemStack>(Collections.nCopies(37, new Stack("stone", 64)));
        slots.set(3, new Stack("food", 8));
        slots.set(36, new Stack("food", 62));
        slots.set(0, new Stack("food", 63));
        slots.set(35, new Stack("", 0));
        var plan = SkewerServingPlan.split(slots, 3, false, new Stack("portion", 1));
        assertEquals(64, plan.items().get(36).getAmount());
        assertEquals(64, plan.items().get(0).getAmount());
        assertEquals(4, plan.items().get(35).getAmount());
        assertTrue(plan.dropped().isEmpty());
        assertEquals(8, slots.get(3).getAmount());
        assertNotSame(slots.get(2), plan.items().get(2));
    }

    @Test void emptyOffhandIsNotStorageButEmptyHotbarIs() {
        var slots = new ArrayList<ItemStack>(Collections.nCopies(37, new Stack("stone", 64)));
        slots.set(4, new Stack("food", 3));
        slots.set(36, new Stack("", 0));
        var serving = new Stack("portion", 1);
        var main = SkewerServingPlan.fromSnapshot(slots, 4, false, serving);
        assertEquals(2, main.dropped().getAmount());
        assertTrue(main.items().get(36).isEmpty());
        Collections.swap(slots, 4, 36);
        var off = SkewerServingPlan.fromSnapshot(slots, 4, true, serving);
        assertEquals(2, off.items().get(4).getAmount());
        assertTrue(off.dropped().isEmpty());
    }
}
