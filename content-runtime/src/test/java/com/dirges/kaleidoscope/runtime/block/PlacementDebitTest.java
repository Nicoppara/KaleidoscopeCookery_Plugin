package com.dirges.kaleidoscope.runtime.block;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlacementDebitTest {
    @Test void repeatedPlacements() {
        for(int size=1;size<=64;size++) {
            int held=size;
            for(int i=0;i<size;i++) {
                int before=held;
                if(i%3!=0) held--; // CE charged the live stack
                if(GuardedBlockItemBehavior.needsDebit(true,false,before,held,true)) held--;
                assertEquals(size-i-1,held);
            }
        }
    }
    @Test void preserveOtherInventoryChanges() {
        assertFalse(GuardedBlockItemBehavior.needsDebit(false,false,2,2,true));
        assertFalse(GuardedBlockItemBehavior.needsDebit(true,true,2,2,true));
        assertFalse(GuardedBlockItemBehavior.needsDebit(true,false,2,2,false));
        assertFalse(GuardedBlockItemBehavior.needsDebit(true,false,2,3,true));
    }
}
