package com.dirges.kaleidoscope.grilling.rack;

import java.util.List;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static com.dirges.kaleidoscope.grilling.rack.AdvancedRackTransactions.matchesStorage;
import static org.junit.jupiter.api.Assertions.*;

class AdvancedRackTransactionsTest {
    private static final class Stack extends ItemStack {
        @Override public boolean equals(Object other) { return this == other; }
        @Override public int hashCode() { return System.identityHashCode(this); }
    }

    @Test void rollbackAcceptsPartialWritesButRejectsUnrelatedChanges() {
        ItemStack first = new Stack();
        ItemStack second = new Stack();
        ItemStack other = new Stack();
        var before = List.of(first, second);
        var after = List.of(second, first);
        assertTrue(matchesStorage(new ItemStack[]{first, second}, before, null));
        assertFalse(matchesStorage(new ItemStack[]{second, second}, before, null));
        assertTrue(matchesStorage(new ItemStack[]{second, second}, before, after));
        assertFalse(matchesStorage(new ItemStack[]{second, other}, before, after));
        assertFalse(matchesStorage(new ItemStack[]{second}, before, after));
    }
}
