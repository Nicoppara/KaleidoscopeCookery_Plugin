package com.dirges.kaleidoscope.tavern.cellar;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import net.momirealms.craftengine.core.util.Direction;
import com.dirges.kaleidoscope.tavern.interior.*;

class FurnitureGeometryTest {
    @Test void cabinetSlots() {
        for (int mask = 0; mask < 64; mask++) {
            boolean insert = (mask & 1) != 0, left = (mask & 2) != 0;
            boolean first = (mask & 4) != 0, second = (mask & 8) != 0;
            boolean wide = (mask & 16) != 0, irregular = (mask & 32) != 0;
            int expected = -1;
            if (wide) {
                if (!insert && first) expected = 0;
            } else if (insert && irregular) {
                if (!first && !second) expected = 0;
            } else {
                for (int slot : left ? new int[]{0,1} : new int[]{1,0}) {
                    if ((slot == 0 ? first : second) == !insert) {
                        expected = slot;
                        break;
                    }
                }
            }
            assertEquals(expected, CabinetLayout.target(insert, left, first, second, wide, irregular));
        }
    }

    @Test void neighbourUpdatesPreserveOppositeSide() {
        for (int mask = 0; mask < 8; mask++) {
            boolean left = (mask & 1) != 0, right = (mask & 2) != 0, connected = (mask & 4) != 0;
            String current = CabinetLayout.connection(left, right);
            assertEquals(CabinetLayout.connection(connected, right), CabinetLayout.neighbor(current, true, connected));
            assertEquals(CabinetLayout.connection(left, connected), CabinetLayout.neighbor(current, false, connected));
        }
    }

    @Test void cachedGeometry() {
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            for (BottleStorageLayout storage : BottleStorageLayout.values()) {
                for (int slot = 0; slot < storage.slots; slot++) {
                    var pose = storage.layout(d, slot);
                    assertNotNull(pose);
                    assertSame(pose, storage.layout(d, slot));
                }
            }
            assertSame(StoolCollision.boxes(d), StoolCollision.boxes(d));
            assertEquals(4, StoolCollision.boxes(d).size());
            for (boolean upper : new boolean[]{false, true}) {
                assertSame(LadderCollision.boxes(d, upper), LadderCollision.boxes(d, upper));
                assertSame(PendantLampShape.outline(d, upper), PendantLampShape.outline(d, upper));
                assertEquals(upper ? 0 : 1, PendantLampShape.outline(d, upper).y());
            }
        }
        assertEquals(12, LadderCollision.boxes(Direction.NORTH, true).getFirst().z());
        assertEquals(4, LadderCollision.boxes(Direction.NORTH, false).getFirst().z());
        assertThrows(IllegalArgumentException.class, () -> CellarLayout.layout(Direction.UP, 0));
    }
}
